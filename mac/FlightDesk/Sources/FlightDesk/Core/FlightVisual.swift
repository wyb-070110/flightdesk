import Foundation
import CoreLocation

// 小组件"配图"用到的三个视觉维度，在数据层算好，macOS 和安卓共用同一套规则。
// 规则说明见 design/widget/DESIGN-widget.md

/// 航程类型
enum FlightCategory: String, Codable, Sendable {
    case domestic        // 国内：同一国家（中国大陆不含港澳台）
    case regional        // 地区：中国大陆 ↔ 港澳台，或港澳台之间
    case international   // 国际：不同国家、同一大洲，且大圆距离 ≤ 6000 km
    case intercontinental // 洲际：跨大洲，或大圆距离 > 6000 km

    var label: String {
        switch self {
        case .domestic: return "国内"
        case .regional: return "地区"
        case .international: return "国际"
        case .intercontinental: return "洲际"
        }
    }
}

/// 天色（按当地时间）
enum SceneTime: String, Codable, Sendable {
    case dawn   // 05:00–07:59
    case day    // 08:00–16:59
    case dusk   // 17:00–19:59
    case night  // 20:00–04:59

    static func at(_ date: Date, in tz: TimeZone) -> SceneTime {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        switch cal.component(.hour, from: date) {
        case 5..<8: return .dawn
        case 8..<17: return .day
        case 17..<20: return .dusk
        default: return .night
        }
    }

    var label: String {
        switch self {
        case .dawn: return "清晨"
        case .day: return "白天"
        case .dusk: return "傍晚"
        case .night: return "夜间"
        }
    }
}

/// 小组件选图用的全部字段
struct FlightVisual: Codable, Hashable, Sendable {
    var category: FlightCategory
    /// 场景天色：未起飞用出发地的出发时间；飞行中用目的地当前时间；已到达用到达地的到达时间
    var sceneTime: SceneTime
    /// 计划飞行时长（分钟）
    var durationMinutes: Int?
    /// 大圆距离（公里），算不出为 nil
    var distanceKm: Int?
}

enum AirportRegion {
    /// 机场 → (国家/地区代码, 大洲)。大洲：AS 亚洲 / OC 大洋洲 / EU 欧洲 / NA 北美 / SA 南美 / AF 非洲
    static let table: [String: (country: String, continent: String)] = [
        // 中国大陆
        "PEK": ("CN", "AS"), "PKX": ("CN", "AS"), "PVG": ("CN", "AS"), "SHA": ("CN", "AS"), "CAN": ("CN", "AS"),
        "SZX": ("CN", "AS"), "CTU": ("CN", "AS"), "TFU": ("CN", "AS"), "CKG": ("CN", "AS"), "KMG": ("CN", "AS"),
        "XIY": ("CN", "AS"), "HGH": ("CN", "AS"), "NKG": ("CN", "AS"), "WUH": ("CN", "AS"), "CSX": ("CN", "AS"),
        "XMN": ("CN", "AS"), "FOC": ("CN", "AS"), "TAO": ("CN", "AS"), "TSN": ("CN", "AS"), "SHE": ("CN", "AS"),
        "DLC": ("CN", "AS"), "HRB": ("CN", "AS"), "CGO": ("CN", "AS"), "SYX": ("CN", "AS"), "HAK": ("CN", "AS"),
        "URC": ("CN", "AS"), "LHW": ("CN", "AS"), "NNG": ("CN", "AS"), "KWE": ("CN", "AS"), "LXA": ("CN", "AS"),
        // 港澳台
        "HKG": ("HK", "AS"), "MFM": ("MO", "AS"), "TPE": ("TW", "AS"),
        // 亚洲
        "NRT": ("JP", "AS"), "HND": ("JP", "AS"), "KIX": ("JP", "AS"), "ICN": ("KR", "AS"), "SIN": ("SG", "AS"),
        "BKK": ("TH", "AS"), "KUL": ("MY", "AS"), "DXB": ("AE", "AS"), "DOH": ("QA", "AS"),
        // 大洋洲
        "AKL": ("NZ", "OC"), "CHC": ("NZ", "OC"), "WLG": ("NZ", "OC"), "ZQN": ("NZ", "OC"), "DUD": ("NZ", "OC"),
        "SYD": ("AU", "OC"), "MEL": ("AU", "OC"), "BNE": ("AU", "OC"), "PER": ("AU", "OC"),
        // 欧洲
        "LHR": ("GB", "EU"), "CDG": ("FR", "EU"), "FRA": ("DE", "EU"), "AMS": ("NL", "EU"), "IST": ("TR", "EU"),
        // 北美
        "LAX": ("US", "NA"), "SFO": ("US", "NA"), "SEA": ("US", "NA"), "JFK": ("US", "NA"), "YVR": ("CA", "NA"),
    ]
}

extension Flight {
    /// 大圆距离（公里）
    var distanceKm: Int? {
        guard let a = AirportDB.coordinate(for: origin.code), let b = AirportDB.coordinate(for: destination.code) else { return nil }
        let m = CLLocation(latitude: a.latitude, longitude: a.longitude)
            .distance(from: CLLocation(latitude: b.latitude, longitude: b.longitude))
        return Int((m / 1000).rounded())
    }

    var category: FlightCategory {
        let o = AirportRegion.table[origin.code.uppercased()]
        let d = AirportRegion.table[destination.code.uppercased()]
        let km = distanceKm
        let greaterChina: Set<String> = ["CN", "HK", "MO", "TW"]
        if let o, let d {
            if o.country == d.country { return .domestic }
            if greaterChina.contains(o.country) && greaterChina.contains(d.country) { return .regional }
            if o.continent != d.continent { return .intercontinental }
            if let km, km > 6000 { return .intercontinental }
            return .international
        }
        // 机场不在表里：只能按距离估计
        if let km { return km > 6000 ? .intercontinental : (km > 2500 ? .international : .domestic) }
        return .domestic
    }

    func visual(at now: Date = Date()) -> FlightVisual {
        let scene: SceneTime
        switch phase {
        case .departed, .diverted, .returned:
            scene = SceneTime.at(now, in: destination.timeZone)
        case .arrived:
            scene = SceneTime.at(arrival.best ?? now, in: destination.timeZone)
        default:
            scene = SceneTime.at(departure.best ?? now, in: origin.timeZone)
        }
        var duration: Int?
        if let dep = departure.planned, let arr = arrival.planned, arr > dep {
            duration = Int(arr.timeIntervalSince(dep) / 60)
        }
        return FlightVisual(category: category, sceneTime: scene, durationMinutes: duration, distanceKm: distanceKm)
    }
}
