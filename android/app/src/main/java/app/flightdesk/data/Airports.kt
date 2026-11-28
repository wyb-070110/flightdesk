package app.flightdesk.data

// 由 Mac 版 AirportDB.swift 生成，三端（Mac / 云端 / 安卓）保持一致。坐标为近似值，只用于地图和时区。
data class Airport(val code: String, val name: String, val lat: Double, val lon: Double, val tz: String, val region: String)

object Airports {
    val byCode: Map<String, Airport> = mapOf(
        "PEK" to Airport("PEK", "北京首都", 40.080, 116.585, "Asia/Shanghai", "CN"),
        "PKX" to Airport("PKX", "北京大兴", 39.509, 116.411, "Asia/Shanghai", "CN"),
        "PVG" to Airport("PVG", "上海浦东", 31.144, 121.808, "Asia/Shanghai", "CN"),
        "SHA" to Airport("SHA", "上海虹桥", 31.198, 121.336, "Asia/Shanghai", "CN"),
        "CAN" to Airport("CAN", "广州白云", 23.392, 113.299, "Asia/Shanghai", "CN"),
        "SZX" to Airport("SZX", "深圳宝安", 22.639, 113.811, "Asia/Shanghai", "CN"),
        "CTU" to Airport("CTU", "成都双流", 30.578, 103.947, "Asia/Shanghai", "CN"),
        "TFU" to Airport("TFU", "成都天府", 30.319, 104.445, "Asia/Shanghai", "CN"),
        "CKG" to Airport("CKG", "重庆江北", 29.719, 106.642, "Asia/Shanghai", "CN"),
        "KMG" to Airport("KMG", "昆明长水", 25.102, 102.929, "Asia/Shanghai", "CN"),
        "XIY" to Airport("XIY", "西安咸阳", 34.447, 108.752, "Asia/Shanghai", "CN"),
        "HGH" to Airport("HGH", "杭州萧山", 30.229, 120.434, "Asia/Shanghai", "CN"),
        "NKG" to Airport("NKG", "南京禄口", 31.742, 118.862, "Asia/Shanghai", "CN"),
        "WUH" to Airport("WUH", "武汉天河", 30.784, 114.208, "Asia/Shanghai", "CN"),
        "CSX" to Airport("CSX", "长沙黄花", 28.189, 113.220, "Asia/Shanghai", "CN"),
        "XMN" to Airport("XMN", "厦门高崎", 24.544, 118.128, "Asia/Shanghai", "CN"),
        "FOC" to Airport("FOC", "福州长乐", 25.935, 119.663, "Asia/Shanghai", "CN"),
        "TAO" to Airport("TAO", "青岛胶东", 36.362, 120.088, "Asia/Shanghai", "CN"),
        "TSN" to Airport("TSN", "天津滨海", 39.124, 117.346, "Asia/Shanghai", "CN"),
        "SHE" to Airport("SHE", "沈阳桃仙", 41.640, 123.483, "Asia/Shanghai", "CN"),
        "DLC" to Airport("DLC", "大连周水子", 38.966, 121.539, "Asia/Shanghai", "CN"),
        "HRB" to Airport("HRB", "哈尔滨太平", 45.623, 126.250, "Asia/Shanghai", "CN"),
        "CGO" to Airport("CGO", "郑州新郑", 34.520, 113.841, "Asia/Shanghai", "CN"),
        "SYX" to Airport("SYX", "三亚凤凰", 18.303, 109.412, "Asia/Shanghai", "CN"),
        "HAK" to Airport("HAK", "海口美兰", 19.935, 110.459, "Asia/Shanghai", "CN"),
        "URC" to Airport("URC", "乌鲁木齐地窝堡", 43.907, 87.474, "Asia/Urumqi", "CN"),
        "LHW" to Airport("LHW", "兰州中川", 36.515, 103.620, "Asia/Shanghai", "CN"),
        "NNG" to Airport("NNG", "南宁吴圩", 22.608, 108.172, "Asia/Shanghai", "CN"),
        "KWE" to Airport("KWE", "贵阳龙洞堡", 26.539, 106.801, "Asia/Shanghai", "CN"),
        "LXA" to Airport("LXA", "拉萨贡嘎", 29.298, 90.912, "Asia/Shanghai", "CN"),
        "DAT" to Airport("DAT", "大同云冈", 40.060, 113.482, "Asia/Shanghai", "CN"),
        "TYN" to Airport("TYN", "太原武宿", 37.747, 112.628, "Asia/Shanghai", "CN"),
        "SJW" to Airport("SJW", "石家庄正定", 38.281, 114.697, "Asia/Shanghai", "CN"),
        "TNA" to Airport("TNA", "济南遥墙", 36.857, 117.216, "Asia/Shanghai", "CN"),
        "HFE" to Airport("HFE", "合肥新桥", 31.987, 116.976, "Asia/Shanghai", "CN"),
        "KHN" to Airport("KHN", "南昌昌北", 28.865, 115.900, "Asia/Shanghai", "CN"),
        "NGB" to Airport("NGB", "宁波栎社", 29.827, 121.462, "Asia/Shanghai", "CN"),
        "WNZ" to Airport("WNZ", "温州龙湾", 27.912, 120.852, "Asia/Shanghai", "CN"),
        "ZUH" to Airport("ZUH", "珠海金湾", 22.006, 113.376, "Asia/Shanghai", "CN"),
        "HET" to Airport("HET", "呼和浩特白塔", 40.851, 111.824, "Asia/Shanghai", "CN"),
        "CGQ" to Airport("CGQ", "长春龙嘉", 43.996, 125.685, "Asia/Shanghai", "CN"),
        "INC" to Airport("INC", "银川河东", 38.322, 106.393, "Asia/Shanghai", "CN"),
        "XNN" to Airport("XNN", "西宁曹家堡", 36.528, 102.043, "Asia/Shanghai", "CN"),
        "HKG" to Airport("HKG", "香港", 22.308, 113.918, "Asia/Hong_Kong", "HK"),
        "MFM" to Airport("MFM", "澳门", 22.149, 113.592, "Asia/Macau", "MO"),
        "TPE" to Airport("TPE", "台北桃园", 25.078, 121.233, "Asia/Taipei", "TW"),
        "NRT" to Airport("NRT", "东京成田", 35.772, 140.393, "Asia/Tokyo", "JP"),
        "HND" to Airport("HND", "东京羽田", 35.549, 139.780, "Asia/Tokyo", "JP"),
        "KIX" to Airport("KIX", "大阪关西", 34.434, 135.244, "Asia/Tokyo", "JP"),
        "ICN" to Airport("ICN", "首尔仁川", 37.460, 126.441, "Asia/Seoul", "KR"),
        "SIN" to Airport("SIN", "新加坡樟宜", 1.364, 103.991, "Asia/Singapore", "SG"),
        "BKK" to Airport("BKK", "曼谷素万那普", 13.690, 100.750, "Asia/Bangkok", "TH"),
        "KUL" to Airport("KUL", "吉隆坡", 2.746, 101.710, "Asia/Kuala_Lumpur", "MY"),
        "DXB" to Airport("DXB", "迪拜", 25.253, 55.364, "Asia/Dubai", "AE"),
        "DOH" to Airport("DOH", "多哈", 25.273, 51.608, "Asia/Qatar", "QA"),
        "AKL" to Airport("AKL", "奥克兰", -37.008, 174.792, "Pacific/Auckland", "NZ"),
        "CHC" to Airport("CHC", "基督城", -43.489, 172.532, "Pacific/Auckland", "NZ"),
        "WLG" to Airport("WLG", "惠灵顿", -41.327, 174.805, "Pacific/Auckland", "NZ"),
        "ZQN" to Airport("ZQN", "皇后镇", -45.021, 168.739, "Pacific/Auckland", "NZ"),
        "DUD" to Airport("DUD", "达尼丁", -45.928, 170.198, "Pacific/Auckland", "NZ"),
        "SYD" to Airport("SYD", "悉尼", -33.946, 151.177, "Australia/Sydney", "AU"),
        "MEL" to Airport("MEL", "墨尔本", -37.669, 144.841, "Australia/Melbourne", "AU"),
        "BNE" to Airport("BNE", "布里斯班", -27.384, 153.117, "Australia/Brisbane", "AU"),
        "PER" to Airport("PER", "珀斯", -31.940, 115.967, "Australia/Perth", "AU"),
        "LHR" to Airport("LHR", "伦敦希思罗", 51.470, -0.454, "Europe/London", "GB"),
        "CDG" to Airport("CDG", "巴黎戴高乐", 49.010, 2.548, "Europe/Paris", "FR"),
        "FRA" to Airport("FRA", "法兰克福", 50.033, 8.571, "Europe/Berlin", "DE"),
        "AMS" to Airport("AMS", "阿姆斯特丹", 52.310, 4.768, "Europe/Amsterdam", "NL"),
        "IST" to Airport("IST", "伊斯坦布尔", 41.262, 28.742, "Europe/Istanbul", "TR"),
        "LAX" to Airport("LAX", "洛杉矶", 33.942, -118.408, "America/Los_Angeles", "US"),
        "SFO" to Airport("SFO", "旧金山", 37.619, -122.375, "America/Los_Angeles", "US"),
        "SEA" to Airport("SEA", "西雅图", 47.450, -122.309, "America/Los_Angeles", "US"),
        "JFK" to Airport("JFK", "纽约肯尼迪", 40.641, -73.778, "America/New_York", "US"),
        "YVR" to Airport("YVR", "温哥华", 49.195, -123.184, "America/Vancouver", "CA"),
    )

    /** 国家/地区 → 大洲，用于判断"洲际" */
    fun continent(region: String): String = when (region) {
        "CN", "HK", "MO", "TW", "JP", "KR", "SG", "TH", "MY", "AE", "QA" -> "AS"
        "NZ", "AU" -> "OC"
        "GB", "FR", "DE", "NL", "TR" -> "EU"
        "US", "CA" -> "NA"
        else -> region
    }
}
