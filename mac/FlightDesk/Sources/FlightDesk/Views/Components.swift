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
            .padding(.horizontal, compact ? 6 : 8)
            .padding(.vertical, compact ? 2 : 3)
            .background(color.opacity(0.14), in: Capsule())
            .overlay(
                Capsule()
                    .strokeBorder(color.opacity(0.28), lineWidth: 0.5)
            )
    }
}

// MARK: - 延误标签

struct DelayBadge: View {
    let minutes: Int?
    var compact: Bool = false

    var body: some View {
        if let minutes, minutes > 0 {
            Text("晚 \(minutes) 分钟")
                .font(compact ? .caption2.weight(.medium) : .caption.weight(.medium))
                .foregroundStyle(.orange)
                .padding(.horizontal, compact ? 5 : 7)
                .padding(.vertical, compact ? 2 : 3)
                .background(Color.orange.opacity(0.14), in: Capsule())
        }
    }
}

// MARK: - 演示数据标签

struct DemoTag: View {
    var body: some View {
        Label("演示数据", systemImage: "sparkles")
            .font(.caption.weight(.medium))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(Color.secondary.opacity(0.12), in: Capsule())
    }
}

// MARK: - 通用卡片容器

struct CardSurface<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        content()
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(Color(nsColor: .controlBackgroundColor))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(Color.primary.opacity(0.08), lineWidth: 1)
            )
    }
}
