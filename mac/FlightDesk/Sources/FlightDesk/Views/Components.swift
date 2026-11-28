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

// MARK: - macOS 27 统一圆角规范（全局对齐系统窗口连续圆角曲率）

enum MacRadius {
    /// 全局统一圆角（卡片、侧栏行程卡、地图、信息格、天气格、菜单栏卡全部统一）
    static let card: CGFloat = 16
    static let inner: CGFloat = 16
    static let control: CGFloat = 16
}

// MARK: - 中转粘连小条（固定长宽比，上下无缝贴合相邻两段行程卡）

struct TransferBridgeStrip: View {
    let info: TransferInfo
    @Environment(\.colorScheme) private var colorScheme

    /// 固定长宽比：无论选中上方航班、下方航班还是调整侧栏宽度，比例始终恒定
    private static let fixedAspectRatio: CGFloat = 7.2

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: MacRadius.card, style: .continuous)
        HStack(spacing: 6) {
            Image(systemName: "arrow.triangle.branch")
                .font(.caption2.weight(.semibold))
            Text("\(info.airportLabel)中转 · \(info.durationText)")
                .font(.caption.weight(.semibold).monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.85)
            Spacer(minLength: 4)
            Text(info.urgency.label)
                .font(.caption2.weight(.bold))
                .padding(.horizontal, 7)
                .padding(.vertical, 2)
                .background(info.urgency.color.opacity(colorScheme == .dark ? 0.24 : 0.16), in: Capsule())
        }
        .foregroundStyle(info.urgency.color)
        .padding(.horizontal, 12)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            if #available(macOS 26.0, *) {
                shape
                    .fill(info.urgency.color.opacity(colorScheme == .dark ? 0.18 : 0.14))
                    .glassEffect(.regular, in: shape)
            } else {
                shape
                    .fill(.ultraThinMaterial)
                    .overlay(shape.fill(info.urgency.color.opacity(0.14)))
                    .overlay(shape.strokeBorder(info.urgency.color.opacity(0.28), lineWidth: 0.75))
            }
        }
        .aspectRatio(Self.fixedAspectRatio, contentMode: .fit)
        // 左右内缩超过卡片 16pt 圆角区，确保上下边缘 100% 紧贴上下两张行程卡水平直边
        .padding(.horizontal, 22)
        .zIndex(1)
    }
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
