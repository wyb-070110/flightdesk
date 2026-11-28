import WidgetKit
import AppKit
import SwiftUI

// 与主 app 共享 Models.swift / AirportDB.swift（编译时一起传给 swiftc）。
// 数据来源：主 app 写的 ~/Library/Application Support/FlightDesk/widget.json
// （widget 在沙盒里，靠 temporary-exception 只读权限访问这个目录）

struct WidgetSnapshot: Codable {
    var generatedAt: Date
    var isDemo: Bool
    var flights: [WatchedFlight]
}

enum SnapshotStore {
    static var url: URL {
        // 沙盒里 homeDirectory 指向容器，这里取真实家目录
        let home = getpwuid(getuid()).flatMap { String(validatingUTF8: $0.pointee.pw_dir) } ?? NSHomeDirectory()
        return URL(fileURLWithPath: home)
            .appendingPathComponent("Library/Application Support/FlightDesk/widget.json")
    }

    static func load() -> WidgetSnapshot? {
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(WidgetSnapshot.self, from: data)
    }
}

// MARK: - Timeline

struct FlightEntry: TimelineEntry {
    let date: Date
    let snapshot: WidgetSnapshot?
    var flights: [WatchedFlight] { snapshot?.flights ?? [] }
    var next: WatchedFlight? { flights.first }
}

struct FlightProvider: TimelineProvider {
    func placeholder(in context: Context) -> FlightEntry {
        FlightEntry(date: Date(), snapshot: PreviewData.snapshot)
    }

    func getSnapshot(in context: Context, completion: @escaping (FlightEntry) -> Void) {
        completion(FlightEntry(date: Date(), snapshot: SnapshotStore.load() ?? PreviewData.snapshot))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<FlightEntry>) -> Void) {
        let snap = SnapshotStore.load()
        let now = Date()
        // 每 5 分钟一个条目，用于推进飞行进度；倒计时文字由系统实时刷新
        let entries = (0..<12).map { FlightEntry(date: now.addingTimeInterval(Double($0) * 300), snapshot: snap) }
        completion(Timeline(entries: entries, policy: .after(now.addingTimeInterval(3600))))
    }
}

// MARK: - Widget

@main
struct FlightDeskWidgets: WidgetBundle {
    var body: some Widget { NextFlightWidget() }
}

struct NextFlightWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "local.flightdesk.next", provider: FlightProvider()) { entry in
            WidgetRoot(entry: entry)
                .containerBackground(for: .widget) { SceneBackground(entry: entry) }
        }
        .configurationDisplayName("FlightDesk 航班")
        .description("下一班关注航班的状态、登机口和倒计时。")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}

/// 读扩展包里的素材（design/widget/assets/，打包时复制到 appex 的 Resources）。
/// 背景场景优先用 Nano Banana 画的位图 `scene-*.jpg`；没有位图的名字（机型、状态图标）用 SVG。
/// 安卓端用同一批文件：jpg 放 res/drawable-nodpi，svg 导入成 VectorDrawable。
enum WidgetAsset {
    private static let extensions = ["jpg", "svg"]

    private static var cache: [String: NSImage] = [:]

    static func image(_ name: String) -> Image {
        if let img = nsImage(name) { return Image(nsImage: img).resizable() }
        return Image(systemName: "photo").resizable()
    }

    static func nsImage(_ name: String) -> NSImage? {
        if let hit = cache[name] { return hit }
        // 渲染测试工具用环境变量指定素材目录；正式运行从扩展包里读
        let devDir = ProcessInfo.processInfo.environment["WIDGET_ASSETS_DIR"]
        let url = extensions.lazy.compactMap { ext -> URL? in
            if let devDir {
                let u = URL(fileURLWithPath: devDir).appendingPathComponent("\(name).\(ext)")
                return FileManager.default.fileExists(atPath: u.path) ? u : nil
            }
            return Bundle.main.url(forResource: name, withExtension: ext)
        }.first
        guard let url, let img = NSImage(contentsOf: url) else { return nil }
        cache[name] = img
        return img
    }
}

struct WidgetRoot: View {
    let entry: FlightEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        Group {
            if let next = entry.next {
                switch family {
                case .systemSmall: SmallView(w: next, now: entry.date)
                case .systemMedium: MediumView(w: next, now: entry.date)
                default: LargeView(flights: entry.flights, now: entry.date)
                }
            } else {
                EmptyStateView(hasSnapshot: entry.snapshot != nil)
            }
        }
        .environment(\.colorScheme, .dark)
        .modifier(SceneTextShadow())
        .widgetURL(URL(string: "flightdesk://open"))
    }
}

/// 压在配图上的文字统一加一层轻阴影，保证在亮天空和云上也清楚；tinted / 单色模式下没有背景图，不加
struct SceneTextShadow: ViewModifier {
    @Environment(\.widgetRenderingMode) private var mode
    func body(content: Content) -> some View {
        if mode == .fullColor {
            content.shadow(color: .black.opacity(0.45), radius: 3, y: 1)
        } else {
            content
        }
    }
}
// MARK: - 预览数据（小组件库里展示用）

enum PreviewData {
    static var snapshot: WidgetSnapshot {
        let now = Date()
        var f = Flight(
            flightNo: "MU5101", date: "", airline: "东方航空", aircraftType: "A350", registration: nil,
            origin: AirportRef(code: "SHA", name: "上海虹桥", city: "上海", terminal: "T2"),
            destination: AirportRef(code: "PEK", name: "北京首都", city: "北京", terminal: "T2"),
            departure: FlightTimes(planned: now.addingTimeInterval(5400), estimated: now.addingTimeInterval(6000), actual: nil),
            arrival: FlightTimes(planned: now.addingTimeInterval(13500), estimated: now.addingTimeInterval(14100), actual: nil),
            phase: .delayed, isDemo: true)
        f.checkInCounters = "H01-H12"
        f.boardingGate = "C12"
        return WidgetSnapshot(generatedAt: now, isDemo: true, flights: [WatchedFlight(flight: f)])
    }
}
