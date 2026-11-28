import Foundation

/// FlightDesk 云端（Cloudflare Worker）客户端。配置后 Mac app 不再自己查飞常准：
/// 查询、关注、刷新都交给云端；云端每 5 分钟盯航班并推送到手机。
struct CloudStatus: Decodable, Sendable {
    struct Cron: Decodable, Sendable { var at: String; var checked: Int; var refreshed: Int; var errors: [String] }
    var hasVariFlightKey: Bool
    var pushEnabled: Bool
    var callsToday: Int
    var dailyCallLimit: Int
    var pollMinutes: Int
    var watchedCount: Int
    var lastCron: Cron?
}

struct CloudClient: FlightProvider {
    let base: URL
    let token: String
    var name: String { "云端（飞常准）" }

    init?(urlString: String, token: String) {
        let s = urlString.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let t = token.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, let url = URL(string: s), let scheme = url.scheme, ["https", "http"].contains(scheme), url.host != nil else { return nil }
        base = url
        self.token = t
    }

    // MARK: FlightProvider

    func flights(number: String, date: String) async throws -> [Flight] {
        try await get("api/search", ["fnum": number, "date": date], as: FlightList.self).flights
    }

    func flights(from: String, to: String, date: String) async throws -> [Flight] {
        try await get("api/search", ["dep": from, "arr": to, "date": date], as: FlightList.self).flights
    }

    func position(registration: String) async throws -> TrackPoint? { nil }  // 云端刷新时会自己取位置

    func weather(airport: String) async throws -> [WeatherDay] {
        try await get("api/weather", ["airport": airport], as: WeatherList.self).days
    }

    // MARK: 关注列表

    func watched() async throws -> [WatchedFlight] {
        try await get("api/flights", [:], as: WatchedList.self).flights
    }

    /// 关注：把已查到的航班直接交给云端（省一次 ¥0.5 的查询）
    func add(_ flight: Flight) async throws -> WatchedFlight {
        try await send("POST", "api/flights", body: ["flight": flight], as: WatchedFlight.self)
    }

    func remove(_ id: String) async throws {
        _ = try await send("DELETE", "api/flights/\(id)", body: nil as [String: String]?, as: OK.self)
    }

    func refresh(_ id: String) async throws -> WatchedFlight {
        try await send("POST", "api/flights/\(id)/refresh", body: nil as [String: String]?, as: WatchedFlight.self)
    }

    func status() async throws -> CloudStatus { try await get("api/status", [:], as: CloudStatus.self) }

    func testPush() async throws { _ = try await send("POST", "api/test-push", body: nil as [String: String]?, as: Sent.self) }

    // MARK: 邮件待确认

    func mail() async throws -> [MailFlight] { try await get("api/mail", [:], as: MailList.self).flights }

    func resolveMail(_ id: String, accept: Bool) async throws {
        _ = try await send("POST", "api/mail/\(id)/\(accept ? "accept" : "ignore")", body: nil as [String: String]?, as: OK.self)
    }

    // MARK: 网络

    private struct FlightList: Decodable { var flights: [Flight] }
    private struct WatchedList: Decodable { var flights: [WatchedFlight] }
    private struct WeatherList: Decodable { var days: [WeatherDay] }
    private struct MailList: Decodable { var flights: [MailFlight] }
    private struct OK: Decodable {}
    private struct Sent: Decodable { var sent: Bool }
    private struct APIError: Decodable { var error: String }

    static let decoder: JSONDecoder = { let d = JSONDecoder(); d.dateDecodingStrategy = .iso8601; return d }()
    static let encoder: JSONEncoder = { let e = JSONEncoder(); e.dateEncodingStrategy = .iso8601; return e }()

    private func get<T: Decodable>(_ path: String, _ query: [String: String], as: T.Type) async throws -> T {
        var comps = URLComponents(url: base.appendingPathComponent(path), resolvingAgainstBaseURL: false)!
        if !query.isEmpty { comps.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) } }
        var req = URLRequest(url: comps.url!)
        return try await perform(&req, as: T.self)
    }

    private func send<T: Decodable, B: Encodable>(_ method: String, _ path: String, body: B?, as: T.Type) async throws -> T {
        var req = URLRequest(url: base.appendingPathComponent(path))
        req.httpMethod = method
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try Self.encoder.encode(body)
        }
        return try await perform(&req, as: T.self)
    }

    private func perform<T: Decodable>(_ req: inout URLRequest, as: T.Type) async throws -> T {
        req.timeoutInterval = 30
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        let (data, resp) = try await URLSession.shared.data(for: req)
        let status = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            let msg = (try? Self.decoder.decode(APIError.self, from: data))?.error ?? String(data: data, encoding: .utf8) ?? ""
            switch status {
            case 401: throw FlightDeskError.api("云端口令不对")
            case 404 where msg.contains("没有找到"): throw FlightDeskError.notFound
            default: throw FlightDeskError.api(msg.isEmpty ? "云端错误 \(status)" : msg)
            }
        }
        if T.self == OK.self { return OK() as! T }
        return try Self.decoder.decode(T.self, from: data)
    }
}
