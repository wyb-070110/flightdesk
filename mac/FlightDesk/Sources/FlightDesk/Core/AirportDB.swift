import Foundation
import CoreLocation

/// 全球 IATA 机场离线库（约 7,900+ 商业机场，来源于开源 mwgg/Airports + 中文常用名覆盖）。
/// 数据打包在 Resources/airports.json，通过 Bundle.module 按需一次性加载到内存。
enum AirportDB {
    struct Entry {
        let name: String
        let lat: Double
        let lon: Double
        let tz: String
        let country: String
        let continent: String
    }

    static func coordinate(for code: String) -> CLLocationCoordinate2D? {
        table[code.uppercased()].map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lon) }
    }

    static func timeZone(for code: String) -> TimeZone? {
        table[code.uppercased()].flatMap { TimeZone(identifier: $0.tz) }
    }

    static func name(for code: String) -> String? {
        table[code.uppercased()]?.name
    }

    static func region(for code: String) -> (country: String, continent: String)? {
        guard let e = table[code.uppercased()], !e.country.isEmpty else { return nil }
        return (e.country, e.continent)
    }

    static let table: [String: Entry] = loadBundledAirports()

    private static func loadBundledAirports() -> [String: Entry] {
        var candidates: [URL?] = [
            Bundle.main.url(forResource: "airports", withExtension: "json"),
        ]
        #if SWIFT_PACKAGE
        candidates.insert(Bundle.module.url(forResource: "airports", withExtension: "json"), at: 0)
        #endif
        guard let url = candidates.compactMap({ $0 }).first,
              let data = try? Data(contentsOf: url),
              let raw = try? JSONSerialization.jsonObject(with: data) as? [String: [Any]] else {
            return fallback
        }
        var out: [String: Entry] = [:]
        out.reserveCapacity(raw.count)
        for (code, arr) in raw {
            guard arr.count >= 6,
                  let name = arr[0] as? String,
                  let lat = (arr[1] as? NSNumber)?.doubleValue,
                  let lon = (arr[2] as? NSNumber)?.doubleValue,
                  let tz = arr[3] as? String,
                  let country = arr[4] as? String,
                  let continent = arr[5] as? String else { continue }
            out[code] = Entry(name: name, lat: lat, lon: lon, tz: tz, country: country, continent: continent)
        }
        return out.isEmpty ? fallback : out
    }

    private static let fallback: [String: Entry] = [
        "PEK": .init(name: "北京首都", lat: 40.080, lon: 116.585, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "PKX": .init(name: "北京大兴", lat: 39.509, lon: 116.411, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "PVG": .init(name: "上海浦东", lat: 31.144, lon: 121.808, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "SHA": .init(name: "上海虹桥", lat: 31.198, lon: 121.336, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "CAN": .init(name: "广州白云", lat: 23.392, lon: 113.299, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "SZX": .init(name: "深圳宝安", lat: 22.639, lon: 113.811, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "WUH": .init(name: "武汉天河", lat: 30.784, lon: 114.208, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "HAK": .init(name: "海口美兰", lat: 19.935, lon: 110.459, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "DAT": .init(name: "大同云冈", lat: 40.060, lon: 113.482, tz: "Asia/Shanghai", country: "CN", continent: "AS"),
        "HKG": .init(name: "香港", lat: 22.308, lon: 113.918, tz: "Asia/Hong_Kong", country: "HK", continent: "AS"),
        "AKL": .init(name: "奥克兰", lat: -37.008, lon: 174.792, tz: "Pacific/Auckland", country: "NZ", continent: "OC"),
    ]
}
