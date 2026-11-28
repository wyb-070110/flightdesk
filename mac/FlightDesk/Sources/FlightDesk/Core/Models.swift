import Foundation
import CoreLocation

// MARK: - 航班状态

enum FlightPhase: String, Codable, CaseIterable, Sendable {
    case scheduled      // 计划
    case checkIn        // 值机中
    case boarding       // 登机中
    case boardingClosed // 登机结束
    case departed       // 已起飞
    case arrived        // 已到达
    case delayed        // 延误
    case cancelled      // 取消
    case diverted       // 备降
    case returned       // 返航
    case unknown

    var label: String {
        switch self {
        case .scheduled: return "计划"
        case .checkIn: return "值机中"
        case .boarding: return "登机中"
        case .boardingClosed: return "登机结束"
        case .departed: return "已起飞"
        case .arrived: return "已到达"
        case .delayed: return "延误"
        case .cancelled: return "取消"
        case .diverted: return "备降"
        case .returned: return "返航"
        case .unknown: return "未知"
        }
    }

    /// 界面用的语义色名：green / orange / red / blue / gray
    var tone: String {
        switch self {
        case .arrived, .departed: return "green"
        case .delayed, .returned, .diverted: return "orange"
        case .cancelled: return "red"
        case .checkIn, .boarding, .boardingClosed: return "blue"
        case .scheduled, .unknown: return "gray"
        }
    }

    var isFinished: Bool { self == .arrived || self == .cancelled }
}

// MARK: - 时间：计划 / 预计 / 实际

struct FlightTimes: Codable, Hashable, Sendable {
    var planned: Date?
    var estimated: Date?
    var actual: Date?

    /// 当前最可信的时间：实际 > 预计 > 计划
    var best: Date? { actual ?? estimated ?? planned }

    /// 相对计划的延误分钟数（正数为晚，负数为早），无法计算时为 nil
    var delayMinutes: Int? {
        guard let planned, let ref = actual ?? estimated else { return nil }
        return Int((ref.timeIntervalSince(planned) / 60).rounded())
    }
}

// MARK: - 机场

struct AirportRef: Codable, Hashable, Sendable {
    var code: String          // IATA 三字码，如 PVG
    var name: String?         // 机场名，如 浦东国际机场
    var city: String?         // 城市名，如 上海
    var terminal: String?     // 航站楼，如 T2
    /// 机场所在时区（用于显示当地时间），未知时为 nil
    var timeZoneID: String?
    /// 数据源给的机场坐标（内置机场表里没有的机场也能画地图）
    var latitude: Double?
    var longitude: Double?

    var coordinate: CLLocationCoordinate2D? {
        if let latitude, let longitude { return CLLocationCoordinate2D(latitude: latitude, longitude: longitude) }
        return AirportDB.coordinate(for: code)
    }

    var timeZone: TimeZone {
        if let id = timeZoneID, let tz = TimeZone(identifier: id) { return tz }
        if let tz = AirportDB.timeZone(for: code) { return tz }
        return TimeZone(identifier: "Asia/Shanghai")!
    }

    var displayName: String { city ?? name ?? code }
}

// MARK: - 位置 / 轨迹

struct TrackPoint: Codable, Hashable, Sendable {
    var time: Date
    var latitude: Double
    var longitude: Double
    var altitudeMeters: Double?
    var speedKmh: Double?
    var heading: Double?
}

// MARK: - 前序航班（同一架飞机执飞的上一班）

struct PreviousFlight: Codable, Hashable, Sendable {
    var flightNo: String
    var origin: AirportRef
    var destination: AirportRef
    var phase: FlightPhase
    var departure: FlightTimes
    var arrival: FlightTimes
}

// MARK: - 航班

struct Flight: Codable, Hashable, Identifiable, Sendable {
    /// 唯一标识：航班号-日期-出发机场
    var id: String { "\(flightNo)-\(date)-\(origin.code)" }

    var flightNo: String            // 如 MU5101
    var date: String                // 出发当地日期 YYYY-MM-DD
    var airline: String?            // 航司名
    var aircraftType: String?       // 机型，如 A350-900
    var registration: String?       // 机号，如 B-1083
    var origin: AirportRef
    var destination: AirportRef
    var departure: FlightTimes
    var arrival: FlightTimes
    var phase: FlightPhase
    var statusText: String?         // 数据源给出的原始状态文字
    var checkInCounters: String?    // 值机柜台，如 "H01-H12"
    var boardingGate: String?       // 登机口
    var baggageClaim: String?       // 行李转盘
    var onTimeRate: String?         // 历史准点率，如 "92%"
    var shareCodes: [String] = []   // 共享航班号
    var previous: PreviousFlight?   // 前序航班
    var position: TrackPoint?       // 最新实时位置（空中时）
    var lastUpdated: Date = Date()
    var isDemo: Bool = false        // 是否为演示数据
    var raw: [String: String] = [:] // 数据源原始字段，调试用
    var extra: FlightExtra? = nil   // 附加信息（登机时间、机位、天气、电话等）

    var departureDelayMinutes: Int? { departure.delayMinutes }
    var arrivalDelayMinutes: Int? { arrival.delayMinutes }

    /// 飞行进度 0...1（按计划/预计时间估算），未起飞为 0，已到达为 1
    func progress(at now: Date = Date()) -> Double {
        if phase == .arrived { return 1 }
        guard let dep = departure.actual ?? departure.best, let arr = arrival.best, arr > dep else { return 0 }
        if now <= dep { return 0 }
        return min(1, max(0, now.timeIntervalSince(dep) / arr.timeIntervalSince(dep)))
    }
}

// MARK: - 关注中的航班

struct WatchedFlight: Codable, Hashable, Identifiable, Sendable {
    var id: String { flight.id }
    var flight: Flight
    var track: [TrackPoint] = []    // 轮询时累积的实际轨迹
    var addedAt: Date = Date()
    var lastError: String?
}

// MARK: - 机场天气（未来 3 天）

// MARK: - 附加信息（字段来自飞常准真实返回，2026-11-28 实测；都可能为空）

struct AirportWeather: Codable, Hashable, Sendable {
    var summary: String
    var tempHigh: String?
    var tempLow: String?

    var text: String {
        var t = summary
        if let h = tempHigh, let l = tempLow { t += " \(l)~\(h)°C" }
        return t
    }
}

struct FlightExtra: Codable, Hashable, Sendable {
    var aircraftName: String?       // Airbus A321-251N neo
    var aircraftAgeYears: Double?   // 机龄（年）
    var distanceKm: Double?
    var durationMinutes: Double?
    var checkInClose: Date?         // 值机截止
    var boardingStart: Date?        // 预计开始登机
    var boardingEnd: Date?          // 预计登机结束
    var premiumCheckIn: String?     // 头等 / 公务舱值机柜台
    var entrance: String?           // 建议进入的门，如 "6、7号门"
    var departureStand: String?     // 出发机位
    var arrivalStand: String?       // 到达机位
    var departureBridge: String?    // 廊桥 / 远机位
    var arrivalBridge: String?
    var delayReason: String?
    var stopover: String?           // 经停
    var departureWeather: AirportWeather?
    var arrivalWeather: AirportWeather?
    var airlinePhone: String?
    var departureAirportPhone: String?
    var arrivalAirportPhone: String?
    var gateOut: Date?              // 撤轮挡
    var gateIn: Date?               // 上轮挡
    var exitTime: Date?             // 预计最快出站
    var cancelTime: Date?
}

struct WeatherDay: Codable, Hashable, Identifiable, Sendable {
    var id: String { date }
    var date: String
    var summary: String
    var tempLow: String?
    var tempHigh: String?
}

// MARK: - 变化（用于通知）

struct FlightChange: Hashable, Sendable {
    var flightNo: String
    var title: String     // 如 "MU5101 登机口变更"
    var body: String      // 如 "C12 → C15"
}
