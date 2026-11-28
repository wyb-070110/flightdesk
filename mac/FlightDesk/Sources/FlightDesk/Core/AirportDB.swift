import Foundation
import CoreLocation

/// 内置常用机场表（坐标为近似值，只用于画地图和推断时区）。
/// 不在表里的机场：地图不画该端点，时区回落到数据源给的偏移或北京时间。
enum AirportDB {
    struct Entry { let name: String; let lat: Double; let lon: Double; let tz: String }

    static func coordinate(for code: String) -> CLLocationCoordinate2D? {
        table[code.uppercased()].map { CLLocationCoordinate2D(latitude: $0.lat, longitude: $0.lon) }
    }
    static func timeZone(for code: String) -> TimeZone? {
        table[code.uppercased()].flatMap { TimeZone(identifier: $0.tz) }
    }
    static func name(for code: String) -> String? { table[code.uppercased()]?.name }

    static let table: [String: Entry] = [
        // 中国大陆
        "PEK": .init(name: "北京首都", lat: 40.080, lon: 116.585, tz: "Asia/Shanghai"),
        "PKX": .init(name: "北京大兴", lat: 39.509, lon: 116.411, tz: "Asia/Shanghai"),
        "PVG": .init(name: "上海浦东", lat: 31.144, lon: 121.808, tz: "Asia/Shanghai"),
        "SHA": .init(name: "上海虹桥", lat: 31.198, lon: 121.336, tz: "Asia/Shanghai"),
        "CAN": .init(name: "广州白云", lat: 23.392, lon: 113.299, tz: "Asia/Shanghai"),
        "SZX": .init(name: "深圳宝安", lat: 22.639, lon: 113.811, tz: "Asia/Shanghai"),
        "CTU": .init(name: "成都双流", lat: 30.578, lon: 103.947, tz: "Asia/Shanghai"),
        "TFU": .init(name: "成都天府", lat: 30.319, lon: 104.445, tz: "Asia/Shanghai"),
        "CKG": .init(name: "重庆江北", lat: 29.719, lon: 106.642, tz: "Asia/Shanghai"),
        "KMG": .init(name: "昆明长水", lat: 25.102, lon: 102.929, tz: "Asia/Shanghai"),
        "XIY": .init(name: "西安咸阳", lat: 34.447, lon: 108.752, tz: "Asia/Shanghai"),
        "HGH": .init(name: "杭州萧山", lat: 30.229, lon: 120.434, tz: "Asia/Shanghai"),
        "NKG": .init(name: "南京禄口", lat: 31.742, lon: 118.862, tz: "Asia/Shanghai"),
        "WUH": .init(name: "武汉天河", lat: 30.784, lon: 114.208, tz: "Asia/Shanghai"),
        "CSX": .init(name: "长沙黄花", lat: 28.189, lon: 113.220, tz: "Asia/Shanghai"),
        "XMN": .init(name: "厦门高崎", lat: 24.544, lon: 118.128, tz: "Asia/Shanghai"),
        "FOC": .init(name: "福州长乐", lat: 25.935, lon: 119.663, tz: "Asia/Shanghai"),
        "TAO": .init(name: "青岛胶东", lat: 36.362, lon: 120.088, tz: "Asia/Shanghai"),
        "TSN": .init(name: "天津滨海", lat: 39.124, lon: 117.346, tz: "Asia/Shanghai"),
        "SHE": .init(name: "沈阳桃仙", lat: 41.640, lon: 123.483, tz: "Asia/Shanghai"),
        "DLC": .init(name: "大连周水子", lat: 38.966, lon: 121.539, tz: "Asia/Shanghai"),
        "HRB": .init(name: "哈尔滨太平", lat: 45.623, lon: 126.250, tz: "Asia/Shanghai"),
        "CGO": .init(name: "郑州新郑", lat: 34.520, lon: 113.841, tz: "Asia/Shanghai"),
        "SYX": .init(name: "三亚凤凰", lat: 18.303, lon: 109.412, tz: "Asia/Shanghai"),
        "HAK": .init(name: "海口美兰", lat: 19.935, lon: 110.459, tz: "Asia/Shanghai"),
        "URC": .init(name: "乌鲁木齐地窝堡", lat: 43.907, lon: 87.474, tz: "Asia/Urumqi"),
        "LHW": .init(name: "兰州中川", lat: 36.515, lon: 103.620, tz: "Asia/Shanghai"),
        "NNG": .init(name: "南宁吴圩", lat: 22.608, lon: 108.172, tz: "Asia/Shanghai"),
        "KWE": .init(name: "贵阳龙洞堡", lat: 26.539, lon: 106.801, tz: "Asia/Shanghai"),
        "LXA": .init(name: "拉萨贡嘎", lat: 29.298, lon: 90.912, tz: "Asia/Shanghai"),
        // 港澳台
        "HKG": .init(name: "香港", lat: 22.308, lon: 113.918, tz: "Asia/Hong_Kong"),
        "MFM": .init(name: "澳门", lat: 22.149, lon: 113.592, tz: "Asia/Macau"),
        "TPE": .init(name: "台北桃园", lat: 25.078, lon: 121.233, tz: "Asia/Taipei"),
        // 亚洲
        "NRT": .init(name: "东京成田", lat: 35.772, lon: 140.393, tz: "Asia/Tokyo"),
        "HND": .init(name: "东京羽田", lat: 35.549, lon: 139.780, tz: "Asia/Tokyo"),
        "KIX": .init(name: "大阪关西", lat: 34.434, lon: 135.244, tz: "Asia/Tokyo"),
        "ICN": .init(name: "首尔仁川", lat: 37.460, lon: 126.441, tz: "Asia/Seoul"),
        "SIN": .init(name: "新加坡樟宜", lat: 1.364, lon: 103.991, tz: "Asia/Singapore"),
        "BKK": .init(name: "曼谷素万那普", lat: 13.690, lon: 100.750, tz: "Asia/Bangkok"),
        "KUL": .init(name: "吉隆坡", lat: 2.746, lon: 101.710, tz: "Asia/Kuala_Lumpur"),
        "DXB": .init(name: "迪拜", lat: 25.253, lon: 55.364, tz: "Asia/Dubai"),
        "DOH": .init(name: "多哈", lat: 25.273, lon: 51.608, tz: "Asia/Qatar"),
        // 大洋洲
        "AKL": .init(name: "奥克兰", lat: -37.008, lon: 174.792, tz: "Pacific/Auckland"),
        "CHC": .init(name: "基督城", lat: -43.489, lon: 172.532, tz: "Pacific/Auckland"),
        "WLG": .init(name: "惠灵顿", lat: -41.327, lon: 174.805, tz: "Pacific/Auckland"),
        "ZQN": .init(name: "皇后镇", lat: -45.021, lon: 168.739, tz: "Pacific/Auckland"),
        "DUD": .init(name: "达尼丁", lat: -45.928, lon: 170.198, tz: "Pacific/Auckland"),
        "SYD": .init(name: "悉尼", lat: -33.946, lon: 151.177, tz: "Australia/Sydney"),
        "MEL": .init(name: "墨尔本", lat: -37.669, lon: 144.841, tz: "Australia/Melbourne"),
        "BNE": .init(name: "布里斯班", lat: -27.384, lon: 153.117, tz: "Australia/Brisbane"),
        "PER": .init(name: "珀斯", lat: -31.940, lon: 115.967, tz: "Australia/Perth"),
        // 欧美
        "LHR": .init(name: "伦敦希思罗", lat: 51.470, lon: -0.454, tz: "Europe/London"),
        "CDG": .init(name: "巴黎戴高乐", lat: 49.010, lon: 2.548, tz: "Europe/Paris"),
        "FRA": .init(name: "法兰克福", lat: 50.033, lon: 8.571, tz: "Europe/Berlin"),
        "AMS": .init(name: "阿姆斯特丹", lat: 52.310, lon: 4.768, tz: "Europe/Amsterdam"),
        "IST": .init(name: "伊斯坦布尔", lat: 41.262, lon: 28.742, tz: "Europe/Istanbul"),
        "LAX": .init(name: "洛杉矶", lat: 33.942, lon: -118.408, tz: "America/Los_Angeles"),
        "SFO": .init(name: "旧金山", lat: 37.619, lon: -122.375, tz: "America/Los_Angeles"),
        "SEA": .init(name: "西雅图", lat: 47.450, lon: -122.309, tz: "America/Los_Angeles"),
        "JFK": .init(name: "纽约肯尼迪", lat: 40.641, lon: -73.778, tz: "America/New_York"),
        "YVR": .init(name: "温哥华", lat: 49.195, lon: -123.184, tz: "America/Vancouver"),
    ]
}
