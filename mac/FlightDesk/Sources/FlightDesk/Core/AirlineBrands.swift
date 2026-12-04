import AppKit
import Foundation
import Observation

/// 航司标志与所属联盟（数据来自 soaring-symbols，经 FlightDesk 云端的公开接口 /airlines.json、/airline/MU.svg）。
/// 目录每天取一次，SVG 下载后存在 Caches，macOS 原生就能显示 SVG。
@MainActor
@Observable
final class AirlineBrands {
    static let shared = AirlineBrands()

    struct Airline: Codable, Sendable { var name: String; var slug: String; var color: String?; var alliance: String? }
    struct Alliance: Codable, Sendable { var name: String; var zh: String }
    private struct Index: Codable { var airlines: [String: Airline]; var alliances: [String: Alliance] }

    private(set) var airlines: [String: Airline] = [:]
    private(set) var alliances: [String: Alliance] = [:]
    private(set) var images: [String: NSImage] = [:]      // "airline/MU" / "alliance/skyteam"

    @ObservationIgnored private var loadingIndex = false
    @ObservationIgnored private var requested: Set<String> = []

    private init() {
        if let data = try? Data(contentsOf: Self.cacheDir.appendingPathComponent("airlines.json")),
           let idx = try? JSONDecoder().decode(Index.self, from: data) {
            airlines = idx.airlines
            alliances = idx.alliances
        }
    }

    /// 航班号前两位就是航司二字码（MU5101 → MU）
    static func code(of flightNo: String) -> String { String(flightNo.uppercased().prefix(2)) }

    func airline(for flightNo: String) -> Airline? {
        refreshIndexIfNeeded()
        return airlines[Self.code(of: flightNo)]
    }

    func alliance(for flightNo: String) -> (slug: String, info: Alliance)? {
        guard let slug = airline(for: flightNo)?.alliance, let info = alliances[slug] else { return nil }
        return (slug, info)
    }

    /// 取图；没有缓存时后台下载，下载完界面自动刷新
    func image(_ kind: String, _ key: String) -> NSImage? {
        let id = "\(kind)/\(key)"
        if let img = images[id] { return img }
        let file = Self.cacheDir.appendingPathComponent("\(kind)-\(key).svg")
        if let data = try? Data(contentsOf: file), let img = NSImage(data: data) {
            images[id] = img
            return img
        }
        guard !requested.contains(id), let base = Self.base else { return nil }
        requested.insert(id)
        Task {
            guard let (data, resp) = try? await URLSession.shared.data(from: base.appendingPathComponent("\(kind)/\(key).svg")),
                  (resp as? HTTPURLResponse)?.statusCode == 200, let img = NSImage(data: data) else { return }
            try? data.write(to: file, options: .atomic)
            images[id] = img
        }
        return nil
    }

    private func refreshIndexIfNeeded() {
        let file = Self.cacheDir.appendingPathComponent("airlines.json")
        let age = (try? file.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate).map { Date().timeIntervalSince($0) }
        guard !loadingIndex, airlines.isEmpty || (age ?? .infinity) > 86400, let base = Self.base else { return }
        loadingIndex = true
        Task {
            defer { loadingIndex = false }
            // 不用系统 HTTP 缓存：目录会补充新航司，自己按文件日期每天取一次就够了
            let req = URLRequest(url: base.appendingPathComponent("airlines.json"), cachePolicy: .reloadIgnoringLocalCacheData)
            guard let (data, resp) = try? await URLSession.shared.data(for: req),
                  (resp as? HTTPURLResponse)?.statusCode == 200,
                  let idx = try? JSONDecoder().decode(Index.self, from: data) else { return }
            try? data.write(to: file, options: .atomic)
            airlines = idx.airlines
            alliances = idx.alliances
        }
    }

    /// 标志从你自己的 FlightDesk 云端取（公开接口，不需要口令）；没配云端就不显示
    private static var base: URL? {
        let s = (UserDefaults.standard.string(forKey: "cloudURL") ?? "").trimmingCharacters(in: CharacterSet(charactersIn: "/ "))
        guard let url = URL(string: s), url.scheme == "https" || url.scheme == "http" else { return nil }
        return url
    }

    private static let cacheDir: URL = {
        let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("FlightDesk/brands", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }()
}
