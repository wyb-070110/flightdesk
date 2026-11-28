import Foundation
import SwiftUI

enum TransferUrgency: Sendable {
    case comfortable
    case moderate
    case tight
    case critical

    var label: String {
        switch self {
        case .comfortable: return "充足"
        case .moderate: return "适中"
        case .tight: return "紧张"
        case .critical: return "赶机危险"
        }
    }

    var color: Color {
        switch self {
        case .comfortable: return .green
        case .moderate: return .blue
        case .tight: return .orange
        case .critical: return .red
        }
    }
}

struct TransferInfo: Hashable, Sendable {
    let layoverMinutes: Int
    let airportLabel: String
    let terminalNote: String?
    let sameAirline: Bool
    let crossAirport: Bool
    let isInternational: Bool
    let urgency: TransferUrgency

    var durationText: String {
        guard layoverMinutes > 0 else { return "已重叠" }
        let h = layoverMinutes / 60
        let m = layoverMinutes % 60
        if h > 0 && m > 0 { return "\(h)h \(m)m" }
        if h > 0 { return "\(h)h" }
        return "\(m)m"
    }

    var titleText: String {
        if crossAirport { return "跨机场中转" }
        if sameAirline && isInternational { return "国际联程中转" }
        if sameAirline { return "同航司中转" }
        if isInternational { return "国际自转" }
        return "中转"
    }
}

enum TransferDetector {
    private static let cityGroups: [String: String] = [
        "PEK": "BJS", "PKX": "BJS",
        "SHA": "SHA", "PVG": "SHA",
        "CTU": "CTU", "TFU": "CTU",
        "NRT": "TYO", "HND": "TYO",
        "ICN": "SEL", "GMP": "SEL",
        "LHR": "LON", "LGW": "LON", "STN": "LON", "LTN": "LON",
        "JFK": "NYC", "EWR": "NYC", "LGA": "NYC",
        "BKK": "BKK", "DMK": "BKK",
        "TPE": "TPE", "TSA": "TPE",
        "CDG": "PAR", "ORY": "PAR",
    ]

    private static func cityKey(_ code: String) -> String {
        let u = code.uppercased()
        return cityGroups[u] ?? u
    }

    static func between(_ prev: Flight, _ next: Flight) -> TransferInfo? {
        if prev.phase == .cancelled || next.phase == .cancelled { return nil }
        let prevOriginCity = cityKey(prev.origin.code)
        let prevDestCode = prev.destination.code.uppercased()
        let nextOriginCode = next.origin.code.uppercased()
        let nextDestCity = cityKey(next.destination.code)

        if prevOriginCity == nextDestCity { return nil }

        let sameAirport = prevDestCode == nextOriginCode
        let crossAirport = !sameAirport && cityKey(prevDestCode) == cityKey(nextOriginCode)
        if !sameAirport && !crossAirport { return nil }

        guard let plannedArr = prev.arrival.planned ?? prev.arrival.best,
              let plannedDep = next.departure.planned ?? next.departure.best else { return nil }
        let plannedMin = Int(plannedDep.timeIntervalSince(plannedArr) / 60)
        guard plannedMin >= 45 && plannedMin <= 24 * 60 else { return nil }

        let liveArr = prev.arrival.best ?? plannedArr
        let liveDep = next.departure.best ?? plannedDep
        let liveMin = Int(liveDep.timeIntervalSince(liveArr) / 60)

        let sameAirline = prev.flightNo.prefix(2).caseInsensitiveCompare(next.flightNo.prefix(2)) == .orderedSame
        let isIntl = prev.category != .domestic || next.category != .domestic

        let urgency: TransferUrgency
        if crossAirport {
            urgency = liveMin < 120 ? .critical : (liveMin < 180 ? .tight : (liveMin < 240 ? .moderate : .comfortable))
        } else if isIntl {
            urgency = liveMin < 75 ? .critical : (liveMin < 120 ? .tight : (liveMin < 180 ? .moderate : .comfortable))
        } else {
            urgency = liveMin < 45 ? .critical : (liveMin < 75 ? .tight : (liveMin < 120 ? .moderate : .comfortable))
        }

        let airportLabel = crossAirport ? "\(prevDestCode) → \(nextOriginCode)" : (prev.destination.city ?? prev.destination.name ?? prevDestCode)
        let t1 = prev.destination.terminal?.trimmingCharacters(in: .whitespacesAndNewlines)
        let t2 = next.origin.terminal?.trimmingCharacters(in: .whitespacesAndNewlines)
        let terminalNote: String? = if crossAirport {
            "需换机场"
        } else if let t1, !t1.isEmpty, let t2, !t2.isEmpty {
            t1.caseInsensitiveCompare(t2) == .orderedSame ? "同航站楼 \(t1)" : "换航站楼 \(t1) → \(t2)"
        } else {
            nil
        }

        return TransferInfo(
            layoverMinutes: liveMin,
            airportLabel: airportLabel,
            terminalNote: terminalNote,
            sameAirline: sameAirline,
            crossAirport: crossAirport,
            isInternational: isIntl,
            urgency: urgency
        )
    }
}
