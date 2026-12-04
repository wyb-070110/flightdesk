import AppKit
import SwiftUI

// MARK: - 时间格式化（按机场当地时区）

enum TimeFmt {
    /// 格式化为 HH:mm，nil 返回 "--"
    static func hm(_ d: Date?, _ tz: TimeZone) -> String {
        guard let d else { return "--" }
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = tz
        fmt.dateFormat = "HH:mm"
        return fmt.string(from: d)
    }

    /// 格式化为 MM/dd，例如 "11/28"，nil 返回 "--"
    static func md(_ d: Date?, _ tz: TimeZone) -> String {
        guard let d else { return "--" }
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = tz
        fmt.dateFormat = "MM/dd"
        return fmt.string(from: d)
    }

    /// 当地日期 + 星期，例如 "11/28 周六"，nil 返回 "--"
    static func dateLabel(_ d: Date?, _ tz: TimeZone) -> String {
        guard let d else { return "--" }
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "zh_CN")
        fmt.timeZone = tz
        fmt.dateFormat = "MM/dd EEE"
        return fmt.string(from: d)
    }

    /// d 的当地日期比 base 的当地日期晚几天（跨日界线可能为负），任一为 nil 返回 0
    static func dayOffset(_ d: Date?, _ tz: TimeZone, from base: Date?, _ baseTz: TimeZone) -> Int {
        guard let d, let base else { return 0 }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let a = cal.dateComponents([.year, .month, .day], from: d)
        cal.timeZone = baseTz
        let b = cal.dateComponents([.year, .month, .day], from: base)
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(identifier: "UTC")!
        guard let da = utc.date(from: a), let db = utc.date(from: b) else { return 0 }
        return utc.dateComponents([.day], from: db, to: da).day ?? 0
    }

    /// "20:13"，跨天时 "00:40 +1"
    static func hm(_ d: Date?, _ tz: TimeZone, relativeTo base: Date?, _ baseTz: TimeZone) -> String {
        let s = hm(d, tz)
        let off = dayOffset(d, tz, from: base, baseTz)
        return off == 0 || d == nil ? s : "\(s) \(off > 0 ? "+" : "")\(off)"
    }

    /// 相对时间（中文），例如 "2 分钟前"
    static func relative(_ d: Date) -> String {
        if abs(d.timeIntervalSinceNow) < 30 { return "刚刚" }
        let fmt = RelativeDateTimeFormatter()
        fmt.locale = Locale(identifier: "zh_CN")
        fmt.unitsStyle = .short
        return fmt.localizedString(for: d, relativeTo: Date())
    }
}

// MARK: - macOS 27 氛围画布背景（严格用 GeometryReader 限制尺寸，绝不撑破外层 ScrollView）

struct MacAtmosphericBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme

    private var image: NSImage? {
        let name = colorScheme == .dark ? "bg_app_dark" : "bg_app_light"
        var candidates: [URL?] = [
            Bundle.main.url(forResource: name, withExtension: "jpg"),
        ]
        #if SWIFT_PACKAGE
        candidates.insert(Bundle.module.url(forResource: name, withExtension: "jpg"), at: 0)
        #endif
        guard let url = candidates.compactMap({ $0 }).first else { return nil }
        return NSImage(contentsOf: url)
    }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                Color(nsColor: .windowBackgroundColor)

                if let nsImage = image {
                    Image(nsImage: nsImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: geo.size.width, height: geo.size.height, alignment: .top)
                        .clipped()
                        .opacity(colorScheme == .dark ? 0.85 : 0.72)
                }

                LinearGradient(
                    stops: colorScheme == .dark ? [
                        .init(color: Color.clear, location: 0.0),
                        .init(color: Color.black.opacity(0.28), location: 0.55),
                        .init(color: Color(nsColor: .windowBackgroundColor).opacity(0.92), location: 1.0),
                    ] : [
                        .init(color: Color.white.opacity(0.10), location: 0.0),
                        .init(color: Color(nsColor: .windowBackgroundColor).opacity(0.45), location: 0.55),
                        .init(color: Color(nsColor: .windowBackgroundColor).opacity(0.90), location: 1.0),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }
}

// MARK: - 登机牌配色（与安卓一致：纸白 / 石墨、发丝线、灰标签）

extension Color {
    private static func dynamic(light: NSColor, dark: NSColor) -> Color {
        Color(nsColor: NSColor(name: nil) { ap in
            ap.bestMatch(from: [.darkAqua, .aqua]) == .darkAqua ? dark : light
        })
    }
    /// 票面纸色（不透明）
    static let ticketPaper = dynamic(light: .white, dark: NSColor(srgbRed: 0.106, green: 0.122, blue: 0.153, alpha: 1))
    /// 纸面上的次级底色
    static let ticketInner = dynamic(light: NSColor(srgbRed: 0.953, green: 0.961, blue: 0.976, alpha: 1),
                                     dark: NSColor(srgbRed: 0.141, green: 0.161, blue: 0.204, alpha: 1))
    /// 发丝分隔线
    static let hairline = dynamic(light: NSColor(srgbRed: 0.902, green: 0.914, blue: 0.941, alpha: 1),
                                  dark: NSColor(srgbRed: 0.196, green: 0.220, blue: 0.271, alpha: 1))
    /// 次要文字
    static let ticketMuted = dynamic(light: NSColor(srgbRed: 0.478, green: 0.506, blue: 0.569, alpha: 1),
                                     dark: NSColor(srgbRed: 0.604, green: 0.631, blue: 0.690, alpha: 1))
}

extension Font {
    /// 票面数字：窄体粗体（三字码、时刻、航班号）
    static func ticket(_ size: CGFloat, weight: Font.Weight = .bold) -> Font {
        .system(size: size, weight: weight).width(.condensed).monospacedDigit()
    }
}

/// "中国东方航空股份有限公司" → "中国东方航空"
func shortAirline(_ name: String?) -> String? {
    guard var s = name?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return nil }
    for suffix in ["股份有限公司", "有限责任公司", "有限公司", "集团"] where s.hasSuffix(suffix) {
        s = String(s.dropLast(suffix.count))
    }
    return s.isEmpty ? nil : s
}

/// 紧凑倒计时："40 天"、"1 天 5 时"、"3 时 20 分"
func compactSpan(_ seconds: TimeInterval) -> String {
    let mins = max(0, Int(seconds / 60))
    let days = mins / 1440, hours = (mins % 1440) / 60, m = mins % 60
    if days >= 2 { return "\(days) 天" }
    if days == 1 { return "1 天 \(hours) 时" }
    if hours > 0 { return "\(hours) 时 \(m) 分" }
    return "\(m) 分"
}

/// 票根最后一格：起飞前倒计时、飞行中距落地、落地后行李转盘
func stubStatus(_ f: Flight, now: Date = Date()) -> (String, String) {
    switch f.phase {
    case .cancelled: return ("状态", "已取消")
    case .arrived: return ("行李转盘", f.baggageClaim.flatMap { $0.isEmpty ? nil : $0 } ?? "已到达")
    case .departed:
        if let a = f.arrival.best, a > now { return ("距落地", compactSpan(a.timeIntervalSince(now))) }
        return ("距落地", "飞行中")
    default:
        if let d = f.departure.best, d > now { return ("距起飞", compactSpan(d.timeIntervalSince(now))) }
        return ("距起飞", "—")
    }
}

// MARK: - 航班状态：彩色小圆点 + 文字

extension FlightPhase {
    var toneColor: Color {
        switch tone {
        case "green": return .green
        case "orange": return .orange
        case "red": return .red
        case "blue": return .blue
        default: return .ticketMuted
        }
    }
}

struct PhaseBadge: View {
    let phase: FlightPhase
    var compact: Bool = false

    var body: some View {
        HStack(spacing: 5) {
            Circle().fill(phase.toneColor).frame(width: compact ? 6 : 7, height: compact ? 6 : 7)
            Text(phase.label)
                .font(compact ? .caption.weight(.semibold) : .subheadline.weight(.semibold))
                .foregroundStyle(phase.toneColor)
                .contentTransition(.opacity)
        }
        .animation(.easeOut(duration: 0.2), value: phase.label)
    }
}

// MARK: - 航线类型（国内/地区/国际/洲际）：纯文字

struct CategoryBadge: View {
    let category: FlightCategory
    var compact: Bool = false

    private var color: Color {
        switch category {
        case .domestic: return .blue
        case .regional: return .teal
        case .international: return .purple
        case .intercontinental: return .orange
        }
    }

    var body: some View {
        Text(category.label)
            .font(compact ? .caption2.weight(.medium) : .caption.weight(.medium))
            .foregroundStyle(color)
    }
}

// MARK: - 延误：橙色文字

struct DelayBadge: View {
    let minutes: Int?
    var compact: Bool = false

    var body: some View {
        if let minutes, minutes > 0 {
            Text("晚 \(minutes) 分钟")
                .font(compact ? .caption2.weight(.semibold).monospacedDigit() : .caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(.orange)
        }
    }
}

// MARK: - 演示数据标签

struct DemoTag: View {
    var body: some View {
        Label("演示数据", systemImage: "sparkles")
            .font(.caption.weight(.medium))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 9)
            .padding(.vertical, 4)
            .background(.ultraThinMaterial, in: Capsule())
    }
}

// MARK: - macOS 统一圆角规范（全局对齐系统窗口连续圆角曲率）

enum MacRadius {
    /// 全局统一圆角（卡片、侧栏行程卡、地图、信息格、天气格、菜单栏卡全部统一）
    static let card: CGFloat = 18
    static let inner: CGFloat = 12
    static let control: CGFloat = 10
}

// MARK: - 中转提示：两张票之间的一行字

struct TransferBridgeStrip: View {
    let info: TransferInfo

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: "arrow.triangle.branch")
                .font(.caption2.weight(.semibold))
            Text("\(info.airportLabel)中转 \(info.durationText) · \(info.urgency.label)")
                .font(.caption.weight(.semibold).monospacedDigit())
                .lineLimit(1)
        }
        .foregroundStyle(info.urgency.color)
        .frame(maxWidth: .infinity)
        .padding(.vertical, 7)
        .allowsHitTesting(false)
    }
}

// MARK: - 登机牌

/// 票的一截：上半截底部两角、下半截顶部两角挖半圆缺口
struct TicketPartShape: Shape {
    var corner: CGFloat = 18
    var notch: CGFloat = 8
    var notchAtTop: Bool

    func path(in rect: CGRect) -> Path {
        let base = notchAtTop
            ? UnevenRoundedRectangle(bottomLeadingRadius: corner, bottomTrailingRadius: corner, style: .continuous).path(in: rect)
            : UnevenRoundedRectangle(topLeadingRadius: corner, topTrailingRadius: corner, style: .continuous).path(in: rect)
        let y = notchAtTop ? rect.minY : rect.maxY
        var holes = Path()
        holes.addEllipse(in: CGRect(x: rect.minX - notch, y: y - notch, width: notch * 2, height: notch * 2))
        holes.addEllipse(in: CGRect(x: rect.maxX - notch, y: y - notch, width: notch * 2, height: notch * 2))
        return base.subtracting(holes)
    }
}

/// 登机牌：票面 + 虚线撕口 + 票根。选中时票根填强调色。
struct Ticket<Face: View, Stub: View>: View {
    var selected: Bool = false
    var corner: CGFloat = 18
    var padding: CGFloat = 16
    @ViewBuilder let face: () -> Face
    @ViewBuilder let stub: () -> Stub

    var body: some View {
        let notch: CGFloat = 8
        VStack(spacing: 0) {
            face()
                .padding(.horizontal, padding)
                .padding(.top, padding)
                .padding(.bottom, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.ticketPaper, in: TicketPartShape(corner: corner, notch: notch, notchAtTop: false))
            HStack(alignment: .top, spacing: 12) { stub() }
                .padding(.horizontal, padding)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .foregroundStyle(selected ? Color.white : Color.primary)
                .environment(\.ticketStubSelected, selected)
                .background(selected ? Color.accentColor : Color.ticketPaper,
                            in: TicketPartShape(corner: corner, notch: notch, notchAtTop: true))
                .overlay(alignment: .top) {
                    if !selected {
                        Line()
                            .stroke(Color.hairline, style: StrokeStyle(lineWidth: 1.2, dash: [5, 4]))
                            .frame(height: 1)
                            .padding(.horizontal, notch + 5)
                    }
                }
        }
        .compositingGroup()
        .shadow(color: .black.opacity(0.06), radius: 8, y: 3)
        .animation(.easeOut(duration: 0.18), value: selected)
    }

    private struct Line: Shape {
        func path(in rect: CGRect) -> Path {
            var p = Path(); p.move(to: CGPoint(x: rect.minX, y: rect.midY)); p.addLine(to: CGPoint(x: rect.maxX, y: rect.midY)); return p
        }
    }
}

private struct TicketStubSelectedKey: EnvironmentKey { static let defaultValue = false }
extension EnvironmentValues {
    var ticketStubSelected: Bool {
        get { self[TicketStubSelectedKey.self] }
        set { self[TicketStubSelectedKey.self] = newValue }
    }
}

/// 票根里的一格：小标签 + 值
struct StubCell: View {
    let label: String
    let value: String
    var alignTrailing = false
    @Environment(\.ticketStubSelected) private var selected

    var body: some View {
        VStack(alignment: alignTrailing ? .trailing : .leading, spacing: 1) {
            Text(label)
                .font(.caption2)
                .foregroundStyle(selected ? Color.white.opacity(0.75) : Color.ticketMuted)
            Text(value)
                .font(.subheadline.weight(.semibold).monospacedDigit())
                .foregroundStyle(selected ? Color.white : (value == "—" ? Color.ticketMuted : Color.primary))
                .lineLimit(1)
                .contentTransition(.numericText())
        }
        .frame(maxWidth: .infinity, alignment: alignTrailing ? .trailing : .leading)
    }
}

/// 航迹：虚线底轨 + 已飞实线 + 小飞机
struct TicketTrack: View {
    let progress: Double
    var color: Color = .accentColor

    var body: some View {
        GeometryReader { geo in
            let w = max(geo.size.width, 1)
            let x = min(1, max(0, progress)) * (w - 14)
            ZStack(alignment: .leading) {
                Path { p in p.move(to: CGPoint(x: 0, y: 7)); p.addLine(to: CGPoint(x: w, y: 7)) }
                    .stroke(Color.hairline, style: StrokeStyle(lineWidth: 1.4, dash: [4, 4]))
                Rectangle().fill(color).frame(width: x + 7, height: 2).opacity(progress > 0 ? 1 : 0)
                Image(systemName: "airplane")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(color)
                    .offset(x: x)
            }
        }
        .frame(height: 14)
        .animation(.easeInOut(duration: 0.6), value: progress)
    }
}

// MARK: - 纸面分区卡片（不透明，柔和阴影）

struct CardSurface<Content: View>: View {
    var cornerRadius: CGFloat = MacRadius.card
    var padding: CGFloat = 16
    var title: String? = nil
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        VStack(alignment: .leading, spacing: 6) {
            if let title {
                Text(title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(Color.ticketMuted)
            }
            content()
        }
        .padding(padding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.ticketPaper, in: shape)
        .shadow(color: .black.opacity(0.05), radius: 8, y: 3)
    }
}

/// 定义列表的一行：左标签、右数值，上方发丝线
struct DefinitionRow: View {
    let label: String
    let value: String
    var divider = true
    var valueColor: Color = .primary

    var body: some View {
        VStack(spacing: 0) {
            if divider { Rectangle().fill(Color.hairline).frame(height: 0.8) }
            HStack(alignment: .firstTextBaseline) {
                Text(label).foregroundStyle(Color.ticketMuted)
                Spacer(minLength: 12)
                Text(value)
                    .fontWeight(.semibold)
                    .monospacedDigit()
                    .foregroundStyle(valueColor)
                    .multilineTextAlignment(.trailing)
                    .textSelection(.enabled)
            }
            .font(.subheadline)
            .padding(.vertical, 9)
        }
    }
}

// MARK: - 内嵌子区块容器

struct GlassInsetTile<Content: View>: View {
    var cornerRadius: CGFloat = MacRadius.inner
    @ViewBuilder let content: () -> Content

    var body: some View {
        content()
            .background(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous).fill(Color.ticketInner))
    }
}
