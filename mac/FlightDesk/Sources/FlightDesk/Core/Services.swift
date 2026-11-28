import Foundation
import Security
import UserNotifications

// MARK: - Keychain（存 API key）

enum Keychain {
    private static let service = "FlightDesk"

    static func read(_ account: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account,
                                kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func write(_ account: String, _ value: String) {
        delete(account)
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account,
                                kSecValueData as String: Data(value.utf8)]
        SecItemAdd(q as CFDictionary, nil)
    }

    static func delete(_ account: String) {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account]
        SecItemDelete(q as CFDictionary)
    }
}

// MARK: - 通知：Mac 本地通知 + ntfy 推到手机

struct Notifier {
    /// 只有打包成 .app 运行时才能用系统通知（swift run 直接跑没有 bundle id 会崩）
    private var canUseSystem: Bool { Bundle.main.bundleIdentifier != nil && Bundle.main.bundlePath.hasSuffix(".app") }

    func requestPermission() {
        guard canUseSystem else { return }
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    func send(_ changes: [FlightChange], settings: AppSettings) async {
        for c in changes {
            if settings.notifyOnMac && canUseSystem {
                let content = UNMutableNotificationContent()
                content.title = c.title
                content.body = c.body
                content.sound = .default
                let req = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
                try? await UNUserNotificationCenter.current().add(req)
            }
            if settings.pushToPhone, !settings.ntfyTopic.isEmpty {
                await Self.pushNtfy(c, server: settings.ntfyServer, topic: settings.ntfyTopic)
            }
        }
    }

    /// 用 ntfy 的 JSON 发布接口（标题里有中文，放 HTTP 头不安全）
    @discardableResult
    static func pushNtfy(_ c: FlightChange, server: String, topic: String) async -> Bool {
        guard let url = URL(string: server.trimmingCharacters(in: CharacterSet(charactersIn: "/ "))) else { return false }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 15
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let body: [String: Any] = ["topic": topic, "title": c.title, "message": c.body, "priority": 4, "tags": ["airplane"]]
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (_, resp) = try? await URLSession.shared.data(for: req) else { return false }
        return (resp as? HTTPURLResponse)?.statusCode == 200
    }
}
