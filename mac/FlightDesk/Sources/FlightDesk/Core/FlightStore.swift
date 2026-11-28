import Foundation
import Observation
import WidgetKit

struct AppSettings: Codable, Hashable, Sendable {
    /// ntfy 频道名；为空则不推送到手机
    var ntfyTopic: String = ""
    var ntfyServer: String = "https://ntfy.sh"
    /// 临近起飞（4 小时内）及飞行中的刷新间隔，分钟
    var pollMinutes: Int = 5
    var notifyOnMac: Bool = true
    var pushToPhone: Bool = true
    /// 每日最多调用数据接口的次数，防止烧额度
    var dailyCallLimit: Int = 200
}

private struct PersistedState: Codable {
    var watched: [WatchedFlight]
    var settings: AppSettings
    var callDay: String
    var callsToday: Int
}

protocol FlightProvider: Sendable {
    var name: String { get }
    func flights(number: String, date: String) async throws -> [Flight]
    func flights(from: String, to: String, date: String) async throws -> [Flight]
    func position(registration: String) async throws -> TrackPoint?
    func weather(airport: String) async throws -> [WeatherDay]
}

enum FlightDeskError: LocalizedError {
    case quotaExceeded(Int)
    case notFound
    case api(String)

    var errorDescription: String? {
        switch self {
        case .quotaExceeded(let n): return "今天已调用 \(n) 次，达到每日上限（可在设置里调整）"
        case .notFound: return "没有找到这个航班"
        case .api(let msg): return msg
        }
    }
}

/// 全局状态。界面只通过它读数据、发操作。
@MainActor
@Observable
final class FlightStore {
    static let shared = FlightStore()

    // MARK: 给界面读的状态
    private(set) var watched: [WatchedFlight] = []
    var settings = AppSettings() { didSet { save() } }
    private(set) var isRefreshing = false
    private(set) var lastRefresh: Date?
    private(set) var lastError: String?
    private(set) var callsToday = 0
    private(set) var hasAPIKey = false

    /// 既没连云端、也没有 API key 时使用演示数据
    var isUsingDemo: Bool { cloud == nil && !hasAPIKey }
    var providerName: String { provider.name }

    // MARK: 云端（Cloudflare Worker）
    /// 配置了云端地址和口令后不为 nil：查询/关注/刷新都走云端，本机不再轮询飞常准
    private(set) var cloud: CloudClient?
    private(set) var cloudStatus: CloudStatus?
    var isCloud: Bool { cloud != nil }

    var cloudURL: String {
        get { UserDefaults.standard.string(forKey: "cloudURL") ?? "" }
        set { UserDefaults.standard.set(newValue.trimmingCharacters(in: .whitespacesAndNewlines), forKey: "cloudURL"); reloadProvider() }
    }

    /// 云端口令存在只有本用户可读（0600）的文件里，而不是钥匙串：
    /// 本机自签名的 app 每次更新签名都会变，钥匙串会反复弹授权框。
    var cloudToken: String {
        get { Self.readCloudToken() }
        set {
            let t = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            let url = Self.cloudTokenURL
            if t.isEmpty {
                try? FileManager.default.removeItem(at: url)
            } else {
                FileManager.default.createFile(atPath: url.path, contents: Data(t.utf8), attributes: [.posixPermissions: 0o600])
                try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
            }
            reloadProvider()
        }
    }

    private static var cloudTokenURL: URL { stateURL.deletingLastPathComponent().appendingPathComponent("cloud-token") }

    private static func readCloudToken() -> String {
        (try? String(contentsOf: cloudTokenURL, encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    /// 从云端拉关注列表（不花飞常准额度），对比旧数据给 Mac 弹通知；手机推送由云端负责
    func syncFromCloud() async {
        guard let cloud else { return }
        do {
            let list = try await cloud.watched()
            let old = Dictionary(watched.map { ($0.id, $0.flight) }, uniquingKeysWith: { a, _ in a })
            let changes = list.flatMap { w in old[w.id].map { Self.diff(old: $0, new: w.flight) } ?? [] }
            watched = list
            lastRefresh = Date()
            lastError = nil
            save()
            if !changes.isEmpty { await notifier.send(changes, settings: macOnlySettings) }
            cloudStatus = try? await cloud.status()
        } catch {
            lastError = "云端同步失败：\(error.localizedDescription)"
        }
    }

    /// 云端模式下本机只弹 Mac 通知，手机推送交给云端，避免重复
    private var macOnlySettings: AppSettings { var s = settings; s.pushToPhone = false; return s }

    /// 按出发时间排序：未结束的在前
    var upcoming: [WatchedFlight] {
        watched.sorted { a, b in
            if a.flight.phase.isFinished != b.flight.phase.isFinished { return !a.flight.phase.isFinished }
            return (a.flight.departure.best ?? .distantFuture) < (b.flight.departure.best ?? .distantFuture)
        }
    }

    /// 菜单栏显示的"下一班"
    var nextFlight: WatchedFlight? { upcoming.first { !$0.flight.phase.isFinished } }

    // MARK: 内部
    private var provider: FlightProvider = DemoProvider()
    private var callDay = ""
    private var lastPolled: [String: Date] = [:]
    private var pollTask: Task<Void, Never>?
    private let notifier = Notifier()

    private init() {
        load()
        reloadProvider()
    }

    // MARK: API key

    var apiKey: String {
        get { Keychain.read("variflight-api-key") ?? "" }
        set {
            let trimmed = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty { Keychain.delete("variflight-api-key") } else { Keychain.write("variflight-api-key", trimmed) }
            reloadProvider()
        }
    }

    private func reloadProvider() {
        let key = Keychain.read("variflight-api-key") ?? ""
        hasAPIKey = !key.isEmpty
        cloud = CloudClient(urlString: UserDefaults.standard.string(forKey: "cloudURL") ?? "", token: Self.readCloudToken())
        if let cloud {
            provider = cloud
            Task { await syncFromCloud() }
        } else {
            cloudStatus = nil
            provider = hasAPIKey ? VariFlightProvider(apiKey: key) : DemoProvider()
        }
    }

    // MARK: 查询

    func searchByNumber(_ number: String, date: Date) async throws -> [Flight] {
        let fnum = number.uppercased().replacingOccurrences(of: " ", with: "")
        try countCall()
        let result = try await provider.flights(number: fnum, date: Self.dayString(date))
        if result.isEmpty { throw FlightDeskError.notFound }
        return result
    }

    func searchByRoute(from: String, to: String, date: Date) async throws -> [Flight] {
        try countCall()
        let result = try await provider.flights(from: from.uppercased(), to: to.uppercased(), date: Self.dayString(date))
        if result.isEmpty { throw FlightDeskError.notFound }
        return result
    }

    /// 机场天气：同一机场每天最多真实调用一次（飞常准每次 10 积分），缓存存盘，重启 app 也不重复查。
    /// 演示模式用本地假数据，不花额度。
    func weather(airport: String) async throws -> [WeatherDay] {
        let code = airport.uppercased()
        let today = Self.dayString(Date())
        let key = "\(hasAPIKey ? "live" : "demo")-\(code)"
        if let hit = weatherCache[key], hit.day == today { return hit.days }
        try countCall()
        let days = try await provider.weather(airport: code)
        weatherCache[key] = WeatherCacheEntry(day: today, days: days)
        if let data = try? JSONEncoder().encode(weatherCache) {
            try? data.write(to: Self.stateURL.deletingLastPathComponent().appendingPathComponent("weather-cache.json"), options: .atomic)
        }
        return days
    }

    private struct WeatherCacheEntry: Codable { var day: String; var days: [WeatherDay] }
    @ObservationIgnored private var weatherCache: [String: WeatherCacheEntry] = FlightStore.loadWeatherCache()

    private static func loadWeatherCache() -> [String: WeatherCacheEntry] {
        let url = stateURL.deletingLastPathComponent().appendingPathComponent("weather-cache.json")
        guard let data = try? Data(contentsOf: url) else { return [:] }
        return (try? JSONDecoder().decode([String: WeatherCacheEntry].self, from: data)) ?? [:]
    }

    // MARK: 关注

    func isWatched(_ id: String) -> Bool { watched.contains { $0.id == id } }

    func watch(_ flight: Flight) {
        guard !isWatched(flight.id) else { return }
        var w = WatchedFlight(flight: flight)
        if let p = flight.position { w.track = [p] }
        watched.append(w)
        lastPolled[flight.id] = Date()
        save()
        if let cloud {
            Task {
                do { _ = try await cloud.add(flight); await syncFromCloud() }
                catch { lastError = "云端关注失败：\(error.localizedDescription)" }
            }
        }
    }

    func unwatch(_ id: String) {
        watched.removeAll { $0.id == id }
        lastPolled[id] = nil
        save()
        if let cloud {
            Task {
                do { try await cloud.remove(id) }
                catch { lastError = "云端取消关注失败：\(error.localizedDescription)" }
            }
        }
    }

    // MARK: 刷新

    func refreshAll() async {
        for w in watched where !w.flight.phase.isFinished || recentlyArrived(w.flight) {
            await refresh(w.id)
        }
    }

    func refresh(_ id: String) async {
        guard let idx = watched.firstIndex(where: { $0.id == id }) else { return }
        let old = watched[idx]
        isRefreshing = true
        defer { isRefreshing = false; lastRefresh = Date() }
        if let cloud {
            do {
                let w = try await cloud.refresh(id)
                if let i = watched.firstIndex(where: { $0.id == id }) { watched[i] = w }
                lastError = nil
                save()
                let changes = Self.diff(old: old.flight, new: w.flight)
                if !changes.isEmpty { await notifier.send(changes, settings: macOnlySettings) }
            } catch {
                if let i = watched.firstIndex(where: { $0.id == id }) { watched[i].lastError = error.localizedDescription }
                lastError = error.localizedDescription
            }
            return
        }
        do {
            try countCall()
            let list = try await provider.flights(number: old.flight.flightNo, date: old.flight.date)
            guard var fresh = list.first(where: { $0.origin.code == old.flight.origin.code }) ?? list.first else {
                throw FlightDeskError.notFound
            }
            var track = old.track
            if fresh.phase == .departed, let reg = fresh.registration, !reg.isEmpty, (try? countCall()) != nil,
               let pos = try? await provider.position(registration: reg) {
                fresh.position = pos
                if track.last.map({ $0.latitude != pos.latitude || $0.longitude != pos.longitude }) ?? true {
                    track.append(pos)
                }
            }
            guard let i = watched.firstIndex(where: { $0.id == id }) else { return }
            watched[i].flight = fresh
            watched[i].track = track
            watched[i].lastError = nil
            lastPolled[id] = Date()
            lastError = nil
            save()
            let changes = Self.diff(old: old.flight, new: fresh)
            if !changes.isEmpty { await notifier.send(changes, settings: settings) }
        } catch {
            if let i = watched.firstIndex(where: { $0.id == id }) { watched[i].lastError = error.localizedDescription }
            lastError = error.localizedDescription
        }
    }

    /// 启动后台轮询：每分钟检查一次哪些航班到了该刷新的时间
    func start() {
        guard pollTask == nil else { return }
        notifier.requestPermission()
        pollTask = Task { [weak self] in
            while !Task.isCancelled {
                if await self?.isCloud == true {
                    await self?.syncFromCloud()   // 云端在盯航班，本机只同步
                } else {
                    await self?.pollDue()
                }
                try? await Task.sleep(for: .seconds(60))
            }
        }
    }

    func sendTestPush() async {
        if let cloud {
            do { try await cloud.testPush(); lastError = nil } catch { lastError = "云端推送失败：\(error.localizedDescription)" }
            let change = FlightChange(flightNo: "TEST", title: "FlightDesk 测试推送", body: "Mac 通知正常；手机推送由云端发送 ✈️")
            await notifier.send([change], settings: macOnlySettings)
            return
        }
        let change = FlightChange(flightNo: "TEST", title: "FlightDesk 测试推送", body: "如果手机和 Mac 都收到了，推送就配置好了 ✈️")
        await notifier.send([change], settings: settings)
    }

    private func pollDue() async {
        let now = Date()
        for w in watched {
            guard let interval = Self.pollInterval(for: w.flight, minutes: settings.pollMinutes, now: now) else { continue }
            if now.timeIntervalSince(lastPolled[w.id] ?? .distantPast) >= interval {
                await refresh(w.id)
            }
        }
    }

    /// 自适应刷新间隔（秒），nil 表示不用再刷
    nonisolated static func pollInterval(for f: Flight, minutes: Int, now: Date) -> TimeInterval? {
        if f.phase == .cancelled { return nil }
        if f.phase == .arrived {
            // 到达后 1 小时内继续刷，等行李转盘
            if let arr = f.arrival.best, now.timeIntervalSince(arr) < 3600 { return TimeInterval(minutes * 60) }
            return nil
        }
        if f.phase == .departed { return TimeInterval(minutes * 60) }
        guard let dep = f.departure.best else { return 3600 }
        let hours = dep.timeIntervalSince(now) / 3600
        if hours > 24 { return 6 * 3600 }
        if hours > 4 { return 3600 }
        return TimeInterval(minutes * 60)
    }

    private func recentlyArrived(_ f: Flight) -> Bool {
        guard f.phase == .arrived, let arr = f.arrival.best else { return false }
        return Date().timeIntervalSince(arr) < 3600
    }

    // MARK: 变化检测

    nonisolated static func diff(old: Flight, new: Flight) -> [FlightChange] {
        var out: [FlightChange] = []
        let n = new.flightNo
        func changed(_ a: String?, _ b: String?) -> Bool {
            guard let b, !b.isEmpty else { return false }
            return (a ?? "") != b
        }
        if old.phase != new.phase {
            var body = "\(old.phase.label) → \(new.phase.label)"
            if new.phase == .delayed, let d = new.departureDelayMinutes, d > 0 { body += "，预计晚 \(d) 分钟" }
            out.append(FlightChange(flightNo: n, title: "\(n) \(new.phase.label)", body: body))
        }
        if changed(old.boardingGate, new.boardingGate) {
            let body = old.boardingGate.map { "\($0) → \(new.boardingGate!)" } ?? "登机口 \(new.boardingGate!)"
            out.append(FlightChange(flightNo: n, title: "\(n) 登机口\(old.boardingGate == nil ? "公布" : "变更")", body: body))
        }
        if changed(old.checkInCounters, new.checkInCounters) {
            out.append(FlightChange(flightNo: n, title: "\(n) 值机柜台", body: new.checkInCounters!))
        }
        if changed(old.baggageClaim, new.baggageClaim) {
            out.append(FlightChange(flightNo: n, title: "\(n) 行李转盘", body: "转盘 \(new.baggageClaim!)"))
        }
        if let a = old.departure.estimated, let b = new.departure.estimated, abs(b.timeIntervalSince(a)) >= 600, old.phase == new.phase {
            out.append(FlightChange(flightNo: n, title: "\(n) 预计起飞时间变化", body: "\(Self.hm(a, new.origin.timeZone)) → \(Self.hm(b, new.origin.timeZone))"))
        }
        if let op = old.previous, let np = new.previous, op.phase != np.phase,
           np.phase == .departed || np.phase == .arrived || np.phase == .delayed || np.phase == .cancelled {
            out.append(FlightChange(flightNo: n, title: "\(n) 前序航班\(np.phase.label)", body: "\(np.flightNo) \(np.origin.code)→\(np.destination.code)"))
        }
        return out
    }

    // MARK: 额度

    private func countCall() throws {
        let today = Self.dayString(Date())
        if callDay != today { callDay = today; callsToday = 0 }
        if cloud != nil { return }  // 云端自己计数和限额
        guard callsToday < settings.dailyCallLimit else { throw FlightDeskError.quotaExceeded(callsToday) }
        if hasAPIKey { callsToday += 1 }
    }

    // MARK: 工具

    nonisolated static func dayString(_ d: Date, _ tz: TimeZone = .current) -> String {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = tz
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: d)
    }

    nonisolated static func hm(_ d: Date, _ tz: TimeZone) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = tz
        f.dateFormat = "HH:mm"
        return f.string(from: d)
    }

    // MARK: 持久化

    private static var stateURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("FlightDesk", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("state.json")
    }

    private func load() {
        guard let data = try? Data(contentsOf: Self.stateURL),
              let s = try? JSONDecoder().decode(PersistedState.self, from: data) else { return }
        watched = s.watched
        settings = s.settings
        callDay = s.callDay
        callsToday = s.callsToday
    }

    private func save() {
        let s = PersistedState(watched: watched, settings: settings, callDay: callDay, callsToday: callsToday)
        if let data = try? JSONEncoder().encode(s) { try? data.write(to: Self.stateURL, options: .atomic) }
        writeWidgetSnapshot()
    }

    // MARK: 桌面小组件

    /// 小组件读取的精简数据：按时间排序的前 5 个关注航班
    private struct WidgetSnapshot: Codable {
        var generatedAt: Date
        var isDemo: Bool
        var flights: [WatchedFlight]
    }

    private func writeWidgetSnapshot() {
        var flights = Array(upcoming.prefix(5))
        for i in flights.indices { flights[i].track = []; flights[i].flight.raw = [:] }   // 小组件用不到，减小体积
        let snap = WidgetSnapshot(generatedAt: Date(), isDemo: isUsingDemo, flights: flights)
        let url = Self.stateURL.deletingLastPathComponent().appendingPathComponent("widget.json")
        guard let data = try? JSONEncoder().encode(snap), data != (try? Data(contentsOf: url)) else { return }
        try? data.write(to: url, options: .atomic)
        WidgetCenter.shared.reloadAllTimelines()
    }
}
