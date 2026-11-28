import SwiftUI

struct SettingsView: View {
    @Environment(FlightStore.self) private var store
    private var mail: MailImporter { MailImporter.shared }

    @State private var apiKeyDraft: String = ""
    @State private var savedHint: Bool = false
    @State private var isSendingTestPush: Bool = false
    @State private var testPushDone: Bool = false
    @State private var cloudURLDraft: String = ""
    @State private var cloudTokenDraft: String = ""

    var body: some View {
        @Bindable var store = store

        Form {
            Section("云端（Cloudflare，推荐）") {
                TextField("云端地址", text: $cloudURLDraft, prompt: Text("https://flightdesk.xxx.workers.dev"))
                SecureField("口令", text: $cloudTokenDraft)

                HStack(spacing: 8) {
                    Button(store.isCloud ? "保存" : "连接云端") {
                        store.cloudURL = cloudURLDraft
                        store.cloudToken = cloudTokenDraft
                        Task { await store.syncFromCloud(); await mail.sync() }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(cloudURLDraft.isEmpty || cloudTokenDraft.isEmpty)

                    if store.isCloud {
                        Button("断开", role: .destructive) {
                            cloudTokenDraft = ""
                            store.cloudToken = ""
                        }
                    }
                    Spacer()
                    if let s = store.cloudStatus {
                        Text("已连接 · 关注 \(s.watchedCount) 个 · 今日调用 \(s.callsToday)/\(s.dailyCallLimit)")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.green)
                    } else if store.isCloud {
                        Text(store.lastError ?? "正在连接…")
                            .font(.caption)
                            .foregroundStyle(store.lastError == nil ? Color.secondary : Color.red)
                            .lineLimit(2)
                    }
                }

                if let s = store.cloudStatus, !s.hasVariFlightKey {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("云端还没有飞常准 API key，在终端运行：")
                            .font(.caption)
                            .foregroundStyle(.orange)
                        Text("cd cloud/flightdesk-worker && npx wrangler secret put VARIFLIGHT_KEY")
                            .font(.caption.monospaced())
                            .textSelection(.enabled)
                    }
                }

                Text("连接后由云端每 5 分钟盯航班并推送到手机，Mac 关机也不影响；Mac 和安卓共用同一份关注列表。云端模式下飞常准 key 配在云端，下面的 key 不再使用。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section("数据源") {
                HStack {
                    Text("当前数据源")
                    Spacer()
                    Text(store.providerName)
                        .foregroundStyle(.secondary)
                }

                HStack {
                    Text("API Key 状态")
                    Spacer()
                    Text(store.hasAPIKey ? "已配置" : "未配置（使用演示数据）")
                        .foregroundStyle(store.hasAPIKey ? .green : .secondary)
                }

                HStack(spacing: 8) {
                    SecureField("飞常准 API Key", text: $apiKeyDraft)
                        .textFieldStyle(.roundedBorder)

                    Button("保存") {
                        store.apiKey = apiKeyDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        savedHint = true
                    }
                    .buttonStyle(.borderedProminent)

                    if store.hasAPIKey {
                        Button("清除", role: .destructive) {
                            apiKeyDraft = ""
                            store.apiKey = ""
                            savedHint = false
                        }
                    }
                }

                if savedHint {
                    Text("API Key 已保存。")
                        .font(.caption)
                        .foregroundStyle(.green)
                }

                VStack(alignment: .leading, spacing: 4) {
                    Text("填入飞常准 API Key 后即可查询和追踪真实航班动态；留空则自动使用内置演示数据。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Link("申请飞常准 API key", destination: URL(string: "https://mcp.variflight.com/keys")!)
                        .font(.caption)
                }
            }

            Section("推送通知") {
                Toggle("Mac 系统通知", isOn: $store.settings.notifyOnMac)
                Toggle("推送到手机 (ntfy)", isOn: $store.settings.pushToPhone)

                TextField("ntfy 主题 (Topic)", text: $store.settings.ntfyTopic)
                TextField("ntfy 服务器", text: $store.settings.ntfyServer)

                HStack(spacing: 10) {
                    Button {
                        Task {
                            isSendingTestPush = true
                            testPushDone = false
                            await store.sendTestPush()
                            isSendingTestPush = false
                            testPushDone = true
                        }
                    } label: {
                        if isSendingTestPush {
                            ProgressView()
                                .controlSize(.small)
                        } else {
                            Text("发送测试推送")
                        }
                    }
                    .disabled(isSendingTestPush)

                    if testPushDone {
                        Text("已发送测试推送")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }

            Section("Gmail 自动导入") {
                HStack(spacing: 10) {
                    Button {
                        Task { await mail.sync() }
                    } label: {
                        if mail.isSyncing { ProgressView().controlSize(.small) } else { Text("立即同步") }
                    }
                    .disabled(!mail.isConfigured || mail.isSyncing)

                    if !mail.isConfigured {
                        Text("需要先连接云端").font(.caption).foregroundStyle(.secondary)
                    } else if let err = mail.lastError {
                        Text(err).font(.caption).foregroundStyle(.red).lineLimit(2)
                    } else if let t = mail.lastSync {
                        Text("上次同步 \(TimeFmt.relative(t)) · 待确认 \(mail.pending.count) 个")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    Text("在你自己的 Google 账号里运行一个脚本（gmail-import/Code.gs），每 10 分钟扫描出票邮件，找到的航班交给云端，出现在侧栏等你确认。不用 AI，邮件正文不离开 Google。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Link("打开 Google Apps Script", destination: URL(string: "https://script.google.com/home")!)
                        .font(.caption)
                }
            }

            Section("刷新与额度") {
                Stepper(
                    "轮询间隔：\(store.settings.pollMinutes) 分钟",
                    value: $store.settings.pollMinutes,
                    in: 1...30
                )

                Stepper(
                    "每日调用上限：\(store.settings.dailyCallLimit) 次",
                    value: $store.settings.dailyCallLimit,
                    in: 20...2000,
                    step: 20
                )

                HStack {
                    Text("今日已调用 \(store.callsToday) 次")
                        .monospacedDigit()
                    Spacer()
                    Text("上限 \(store.settings.dailyCallLimit) 次")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
        }
        .formStyle(.grouped)
        .frame(width: 460)
        .onAppear {
            cloudURLDraft = store.cloudURL
            cloudTokenDraft = store.cloudToken
            apiKeyDraft = store.apiKey
        }
    }
}
