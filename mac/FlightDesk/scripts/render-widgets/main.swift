// 小组件渲染测试：不经过 WidgetKit，直接把各种航班场景画成一张对照图。
// 用法：scripts/render-widgets.sh  →  dist/widget-matrix.png
import SwiftUI
import AppKit

@MainActor
func scenarios(now: Date) -> [(String, WatchedFlight)] {
    let m: (Double) -> Date = { now.addingTimeInterval($0 * 60) }
    var cal = Calendar(identifier: .gregorian); cal.timeZone = TimeZone(identifier: "Asia/Shanghai")!
    func cn(_ h: Int, _ min: Int) -> Date { // 今天北京时间 h:min
        var c = cal.dateComponents([.year, .month, .day], from: now); c.hour = h; c.minute = min
        return cal.date(from: c)!
    }
    func base(_ no: String, _ al: String, _ o: String, _ oc: String, _ d: String, _ dc: String) -> Flight {
        Flight(flightNo: no, date: "", airline: al, aircraftType: nil, registration: nil,
               origin: AirportRef(code: o, name: AirportDB.name(for: o), city: oc, terminal: "T2"),
               destination: AirportRef(code: d, name: AirportDB.name(for: d), city: dc, terminal: "T1"),
               departure: FlightTimes(), arrival: FlightTimes(), phase: .scheduled)
    }
    // 1 国内 白天 准点
    var a = base("MU5101", "东方航空", "SHA", "上海", "PEK", "北京")
    let depA = cn(13, 30).addingTimeInterval(86400); a.departure = FlightTimes(planned: depA)
    a.arrival = FlightTimes(planned: depA.addingTimeInterval(135 * 60)); a.checkInCounters = "H01-H12"; a.boardingGate = "C12"
    // 2 洲际 夜间 延误 35 分
    var b = base("NZ288", "新西兰航空", "PVG", "上海", "AKL", "奥克兰")
    let depB = cn(22, 40); b.departure = FlightTimes(planned: depB, estimated: depB.addingTimeInterval(35 * 60))
    b.arrival = FlightTimes(planned: depB.addingTimeInterval(690 * 60), estimated: depB.addingTimeInterval(715 * 60))
    b.phase = .delayed; b.checkInCounters = "G01-G10"
    b.previous = PreviousFlight(flightNo: "NZ289", origin: AirportRef(code: "AKL"), destination: AirportRef(code: "PVG"),
                                phase: .departed, departure: FlightTimes(), arrival: FlightTimes(planned: depB.addingTimeInterval(-3 * 3600)))
    // 3 地区 飞行中
    var c = base("CX367", "国泰航空", "PVG", "上海", "HKG", "香港")
    c.departure = FlightTimes(planned: m(-80), actual: m(-75)); c.arrival = FlightTimes(planned: m(65), estimated: m(60))
    c.phase = .departed; c.boardingGate = "D25"
    // 4 国内 已到达 等行李（傍晚）
    var d = base("NZ615", "新西兰航空", "AKL", "奥克兰", "ZQN", "皇后镇")
    d.origin.timeZoneID = "Pacific/Auckland"; d.destination.timeZoneID = "Pacific/Auckland"
    d.departure = FlightTimes(planned: m(-140), actual: m(-135)); d.arrival = FlightTimes(planned: m(-30), actual: m(-28))
    d.phase = .arrived; d.baggageClaim = "3"
    // 5 国际 清晨 取消
    var e = base("JL876", "日本航空", "PVG", "上海", "NRT", "东京")
    let depE = cn(7, 10).addingTimeInterval(86400); e.departure = FlightTimes(planned: depE)
    e.arrival = FlightTimes(planned: depE.addingTimeInterval(170 * 60)); e.phase = .cancelled
    // 6 洲际 白天 登机
    var g = base("CA937", "中国国航", "PEK", "北京", "LHR", "伦敦")
    let depG = cn(12, 20).addingTimeInterval(86400); g.departure = FlightTimes(planned: depG)
    g.arrival = FlightTimes(planned: depG.addingTimeInterval(700 * 60)); g.phase = .boarding; g.boardingGate = "E18"; g.checkInCounters = "F01-F12"
    return [("国内·白天·计划", a), ("洲际·白天·登机", g), ("洲际·夜间·延误", b), ("地区·飞行中", c), ("已到达·转盘", d), ("国际·清晨·取消", e)]
        .map { ($0.0, WatchedFlight(flight: $0.1)) }
}

@MainActor
func card<V: View>(_ v: V, entry: FlightEntry, w: CGFloat, h: CGFloat) -> some View {
    ZStack {
        SceneBackground(entry: entry)
        v.padding(16).modifier(SceneTextShadow())
    }
    .frame(width: w, height: h)
    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    .environment(\.colorScheme, .dark)
    .environment(\.locale, Locale(identifier: "zh_CN"))
}

@MainActor
func run() {
    let now = Date()
    let list = scenarios(now: now)
    let all = list.map(\.1)
    let grid = VStack(alignment: .leading, spacing: 18) {
        ForEach(Array(list.enumerated()), id: \.offset) { i, item in
            let entry = FlightEntry(date: now, snapshot: WidgetSnapshot(generatedAt: now, isDemo: false, flights: [item.1]))
            VStack(alignment: .leading, spacing: 6) {
                Text(item.0).font(.system(size: 13, weight: .semibold)).foregroundStyle(.white)
                HStack(alignment: .top, spacing: 18) {
                    card(SmallView(w: item.1, now: now), entry: entry, w: 170, h: 170)
                    card(MediumView(w: item.1, now: now), entry: entry, w: 364, h: 170)
                    if i == 0 {
                        let le = FlightEntry(date: now, snapshot: WidgetSnapshot(generatedAt: now, isDemo: false, flights: all))
                        card(LargeView(flights: all, now: now), entry: le, w: 364, h: 382)
                    }
                }
            }
        }
    }
    .padding(24)
    .background(Color(white: 0.12))

    let r = ImageRenderer(content: grid)
    r.scale = 2
    guard let img = r.nsImage, let tiff = img.tiffRepresentation,
          let png = NSBitmapImageRep(data: tiff)?.representation(using: .png, properties: [:]) else {
        print("渲染失败"); exit(1)
    }
    let out = CommandLine.arguments.dropFirst().first ?? "widget-matrix.png"
    try! png.write(to: URL(fileURLWithPath: out))
    print("已输出 \(out)")
}

@main
struct RenderMain { static func main() { MainActor.assumeIsolated { run() } } }
