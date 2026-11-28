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
        let fmt = RelativeDateTimeFormatter()
        fmt.locale = Locale(identifier: "zh_CN")
        fmt.unitsStyle = .short
        return fmt.localizedString(for: d, relativeTo: Date())
    }
}

// MARK: - macOS 27 氛围画布背景（浅色晴空云海 / 深色大圆航图）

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
        ZStack {
            Color(nsColor: .windowBackgroundColor)

            if let nsImage = image {
                Image(nsImage: nsImage)
                    .resizable()
                    .scaledToFill()
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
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
        .ignoresSafeArea()
    }
}

// MARK: - 航班状态徽章

struct PhaseBadge: View {
    let phase: FlightPhase
    var compact: Bool = false

    private var color: Color {
        switch phase.tone {
        case "green": return .green
        case "orange": return .orange
        case "red": return .red
        case "blue": return .blue
        default: return .secondary
        }
    }

    var body: some View {
        Text(phase.label)
            .font(compact ? .caption2.weight(.semibold) : .caption.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, compact ? 7 : 9)
            .padding(.vertical, compact ? 2 : 4)
            .background(color.opacity(0.14), in: Capsule())
    }
}

// MARK: - 航线类型徽章（国内/地区/国际/洲际）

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
            .font(compact ? .caption2.weight(.semibold) : .caption.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, compact ? 6 : 8)
            .padding(.vertical, compact ? 2 : 3)
            .background(color.opacity(0.13), in: Capsule())
    }
}

// MARK: - 延误标签

struct DelayBadge: View {
    let minutes: Int?
    var compact: Bool = false

    var body: some View {
        if let minutes, minutes > 0 {
            Text("晚 \(minutes) 分钟")
                .font(compact ? .caption2.weight(.semibold).monospacedDigit() : .caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(.orange)
                .padding(.horizontal, compact ? 6 : 8)
                .padding(.vertical, compact ? 2 : 3)
                .background(Color.orange.opacity(0.15), in: Capsule())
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

// MARK: - macOS 27 同心圆角规范（与系统窗口边界对齐）

enum MacRadius {
    /// 一级卡片与地图容器（与 macOS 27 窗口外圆角保持同心关系）
    static let card: CGFloat = 16
    /// 卡片内嵌区块、信息格、天气格、提示条
    static let inner: CGFloat = 10
    /// 紧凑控件与菜单栏小卡
    static let control: CGFloat = 8
}

// MARK: - macOS 27 Liquid Glass 卡片容器

struct CardSurface<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var cornerRadius: CGFloat = MacRadius.card
    var padding: CGFloat = 16
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        let inner = content()
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)

        if #available(macOS 26.0, *) {
            inner
                .background(
                    shape.fill(colorScheme == .dark ? Color.black.opacity(0.24) : Color.white.opacity(0.52))
                )
                .glassEffect(.regular, in: shape)
        } else {
            inner
                .background(.regularMaterial, in: shape)
                .overlay(
                    shape.strokeBorder(
                        colorScheme == .dark ? Color.white.opacity(0.14) : Color.white.opacity(0.65),
                        lineWidth: 0.75
                    )
                )
                .shadow(color: Color.black.opacity(colorScheme == .dark ? 0.22 : 0.05), radius: 12, y: 4)
        }
    }
}

// MARK: - 内嵌子区块容器（用于时间对比条、天气块、信息格）

struct GlassInsetTile<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    var cornerRadius: CGFloat = MacRadius.inner
    @ViewBuilder let content: () -> Content

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        content()
            .background(
                shape.fill(colorScheme == .dark ? Color.white.opacity(0.06) : Color.black.opacity(0.035))
            )
    }
}
