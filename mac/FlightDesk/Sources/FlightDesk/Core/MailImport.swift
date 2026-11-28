import Foundation
import Observation

/// Gmail 脚本找到、交给云端的一个航班（字段与 Worker /api/mail 一致）
struct MailFlight: Codable, Identifiable, Hashable, Sendable {
    var id: String
    var flightNo: String
    var date: String        // 出发当地日期 yyyy-MM-dd
    var dep: String?
    var arr: String?
    var subject: String?
    var from: String?
    var receivedAt: String?
    var source: String?     // schema / text
}

/// 从云端取"邮件里发现的航班"，在侧栏里让用户点关注或忽略。
/// Gmail 脚本 → 云端 /api/mail → 这里；关注由云端完成，然后同步关注列表。
@MainActor
@Observable
final class MailImporter {
    static let shared = MailImporter()

    private(set) var pending: [MailFlight] = []
    private(set) var lastSync: Date?
    private(set) var lastError: String?
    private(set) var isSyncing = false
    private(set) var working: Set<String> = []

    var isConfigured: Bool { FlightStore.shared.isCloud }

    private var loop: Task<Void, Never>?

    private init() {}

    /// 后台同步：立即一次，之后每 2 分钟一次（只读云端，不花飞常准额度）
    func start() {
        guard loop == nil else { return }
        loop = Task { [weak self] in
            while !Task.isCancelled {
                await self?.sync()
                try? await Task.sleep(for: .seconds(120))
            }
        }
    }

    func sync() async {
        guard let cloud = FlightStore.shared.cloud else { pending = []; return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            pending = try await cloud.mail()
            lastSync = Date()
            lastError = nil
        } catch {
            lastError = "同步失败：\(error.localizedDescription)"
        }
    }

    func accept(_ f: MailFlight) async { await resolve(f, accept: true) }
    func ignore(_ f: MailFlight) async { await resolve(f, accept: false) }

    private func resolve(_ f: MailFlight, accept: Bool) async {
        guard let cloud = FlightStore.shared.cloud else { return }
        working.insert(f.id)
        defer { working.remove(f.id) }
        do {
            try await cloud.resolveMail(f.id, accept: accept)
            pending.removeAll { $0.id == f.id }
            lastError = nil
            if accept { await FlightStore.shared.syncFromCloud() }
        } catch {
            lastError = "\(f.flightNo)：\(error.localizedDescription)"
        }
    }

    static func date(from ymd: String) -> Date {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.date(from: ymd) ?? Date()
    }
}
