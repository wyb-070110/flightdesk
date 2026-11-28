package app.flightdesk.data

import android.content.Context
import org.json.JSONObject

/**
 * 全球 IATA 机场离线库（约 7,900+ 商业机场，来源于开源 mwgg/Airports + 中文常用名覆盖）。
 * 数据文件打包在 assets/airports.json，应用启动时由 FlightDeskApp.onCreate 调用 Airports.init(this) 加载。
 */
data class Airport(
    val code: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val tz: String,
    val region: String,
    val continent: String = "",
)

object Airports {
    @Volatile
    private var loaded: Map<String, Airport>? = null

    val byCode: Map<String, Airport>
        get() = loaded ?: fallback

    fun init(context: Context) {
        if (loaded != null) return
        runCatching {
            val raw = context.assets.open("airports.json").bufferedReader().use { it.readText() }
            val obj = JSONObject(raw)
            val map = HashMap<String, Airport>(obj.length() + 16)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val code = keys.next()
                val arr = obj.optJSONArray(code) ?: continue
                if (arr.length() < 6) continue
                map[code] = Airport(
                    code = code,
                    name = arr.optString(0, code),
                    lat = arr.optDouble(1, 0.0),
                    lon = arr.optDouble(2, 0.0),
                    tz = arr.optString(3, "UTC"),
                    region = arr.optString(4, ""),
                    continent = arr.optString(5, ""),
                )
            }
            if (map.isNotEmpty()) loaded = map
        }
    }

    /** 国家/地区 → 大洲，优先用离线库自带的大洲字段，缺省时按 ISO-2 兜底 */
    fun continent(region: String, code: String? = null): String {
        if (code != null) {
            val c = byCode[code]?.continent
            if (!c.isNullOrEmpty()) return c
        }
        return when (region) {
            "CN", "HK", "MO", "TW", "JP", "KR", "SG", "TH", "MY", "VN", "ID", "PH", "IN", "AE", "QA", "SA" -> "AS"
            "NZ", "AU", "FJ", "PG" -> "OC"
            "GB", "FR", "DE", "NL", "TR", "IT", "ES", "CH", "AT", "BE", "SE", "NO", "DK", "FI", "IE", "PT", "PL", "GR" -> "EU"
            "US", "CA", "MX" -> "NA"
            "BR", "AR", "CL", "CO", "PE" -> "SA"
            "ZA", "EG", "MA", "KE", "ET", "NG" -> "AF"
            else -> region
        }
    }

    /** 单元测试或 assets 未加载时的最小兜底表 */
    private val fallback: Map<String, Airport> = mapOf(
        "PEK" to Airport("PEK", "北京首都", 40.080, 116.585, "Asia/Shanghai", "CN", "AS"),
        "PKX" to Airport("PKX", "北京大兴", 39.509, 116.411, "Asia/Shanghai", "CN", "AS"),
        "PVG" to Airport("PVG", "上海浦东", 31.144, 121.808, "Asia/Shanghai", "CN", "AS"),
        "SHA" to Airport("SHA", "上海虹桥", 31.198, 121.336, "Asia/Shanghai", "CN", "AS"),
        "CAN" to Airport("CAN", "广州白云", 23.392, 113.299, "Asia/Shanghai", "CN", "AS"),
        "SZX" to Airport("SZX", "深圳宝安", 22.639, 113.811, "Asia/Shanghai", "CN", "AS"),
        "WUH" to Airport("WUH", "武汉天河", 30.784, 114.208, "Asia/Shanghai", "CN", "AS"),
        "HAK" to Airport("HAK", "海口美兰", 19.935, 110.459, "Asia/Shanghai", "CN", "AS"),
        "DAT" to Airport("DAT", "大同云冈", 40.060, 113.482, "Asia/Shanghai", "CN", "AS"),
        "HKG" to Airport("HKG", "香港", 22.308, 113.918, "Asia/Hong_Kong", "HK", "AS"),
        "NRT" to Airport("NRT", "东京成田", 35.765, 140.386, "Asia/Tokyo", "JP", "AS"),
        "LHR" to Airport("LHR", "伦敦希思罗", 51.471, -0.453, "Europe/London", "GB", "EU"),
        "AKL" to Airport("AKL", "奥克兰", -37.008, 174.792, "Pacific/Auckland", "NZ", "OC"),
        "ZQN" to Airport("ZQN", "皇后镇", -45.021, 168.739, "Pacific/Auckland", "NZ", "OC"),
    )
}
