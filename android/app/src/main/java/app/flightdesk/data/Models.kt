package app.flightdesk.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

// 与云端 Worker（cloud/flightdesk-worker/src/variflight.ts）输出的 JSON 一致。
// 时间都是 ISO8601（UTC），显示时按机场时区转换。

@Serializable
enum class Phase(val label: String, val tone: Tone) {
    @SerialName("scheduled") SCHEDULED("计划", Tone.GRAY),
    @SerialName("checkIn") CHECK_IN("值机中", Tone.BLUE),
    @SerialName("boarding") BOARDING("登机中", Tone.BLUE),
    @SerialName("boardingClosed") BOARDING_CLOSED("登机结束", Tone.BLUE),
    @SerialName("departed") DEPARTED("飞行中", Tone.GREEN),
    @SerialName("arrived") ARRIVED("已到达", Tone.GREEN),
    @SerialName("delayed") DELAYED("延误", Tone.ORANGE),
    @SerialName("cancelled") CANCELLED("取消", Tone.RED),
    @SerialName("diverted") DIVERTED("备降", Tone.ORANGE),
    @SerialName("returned") RETURNED("返航", Tone.ORANGE),
    @SerialName("unknown") UNKNOWN("未知", Tone.GRAY);

    val isFinished get() = this == ARRIVED || this == CANCELLED
}

enum class Tone { GREEN, ORANGE, RED, BLUE, GRAY }

@Serializable
data class Times(
    val planned: String? = null,
    val estimated: String? = null,
    val actual: String? = null,
) {
    /** 最可信的时间：实际 > 预计 > 计划 */
    val best: Instant? get() = (actual ?: estimated ?: planned)?.let(::parseInstant)
    val plannedAt: Instant? get() = planned?.let(::parseInstant)
    val estimatedAt: Instant? get() = estimated?.let(::parseInstant)
    val actualAt: Instant? get() = actual?.let(::parseInstant)

    /** 相对计划晚了几分钟（负数为提前），算不出时为 null */
    val delayMinutes: Int?
        get() {
            val p = plannedAt ?: return null
            val ref = actualAt ?: estimatedAt ?: return null
            return Duration.between(p, ref).toMinutes().toInt()
        }
}

@Serializable
data class AirportRef(
    val code: String,
    val name: String? = null,
    val city: String? = null,
    val terminal: String? = null,
    val timeZoneID: String? = null,
    /** 数据源给的机场坐标；内置机场表里没有的机场也能画地图 */
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val coordinate: Pair<Double, Double>?
        get() = if (latitude != null && longitude != null) latitude to longitude
        else Airports.byCode[code]?.let { it.lat to it.lon }

    val zone: ZoneId
        get() = runCatching { ZoneId.of(timeZoneID ?: Airports.byCode[code]?.tz ?: "Asia/Shanghai") }
            .getOrDefault(ZoneId.of("Asia/Shanghai"))
    val displayName: String get() = city ?: name ?: Airports.byCode[code]?.name ?: code
}

@Serializable
data class TrackPoint(
    val time: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val speedKmh: Double? = null,
    val heading: Double? = null,
)

@Serializable
data class PreviousFlight(
    val flightNo: String,
    val origin: AirportRef,
    val destination: AirportRef,
    val phase: Phase,
    val departure: Times,
    val arrival: Times,
)

@Serializable
data class Flight(
    val id: String = "",
    val flightNo: String,
    val date: String,
    val airline: String? = null,
    val aircraftType: String? = null,
    val registration: String? = null,
    val origin: AirportRef,
    val destination: AirportRef,
    val departure: Times,
    val arrival: Times,
    val phase: Phase,
    val statusText: String? = null,
    val checkInCounters: String? = null,
    val boardingGate: String? = null,
    val baggageClaim: String? = null,
    val onTimeRate: String? = null,
    val shareCodes: List<String> = emptyList(),
    val previous: PreviousFlight? = null,
    val position: TrackPoint? = null,
    val lastUpdated: String? = null,
    val isDemo: Boolean = false,
    val raw: Map<String, String> = emptyMap(),
    /** 附加信息（登机时间、机位、天气、电话等），见 FlightExtra */
    val extra: FlightExtra? = null,
) {
    /** 唯一标识：航班号-日期-出发机场（与 Mac 版、云端一致） */
    val key: String get() = id.ifEmpty { "$flightNo-$date-${origin.code}" }

    /** 飞行进度 0..1 */
    fun progress(now: Instant = Instant.now()): Double {
        if (phase == Phase.ARRIVED) return 1.0
        val dep = departure.actualAt ?: departure.best ?: return 0.0
        val arr = arrival.best ?: return 0.0
        if (!arr.isAfter(dep) || now.isBefore(dep)) return 0.0
        return (Duration.between(dep, now).seconds.toDouble() / Duration.between(dep, arr).seconds).coerceIn(0.0, 1.0)
    }

    /** 航线类型：国内 / 地区（港澳台）/ 国际 / 洲际 */
    val routeKind: RouteKind get() = RouteKind.of(origin, destination)
}

enum class RouteKind(val label: String) {
    DOMESTIC("国内"), REGIONAL("地区"), INTERNATIONAL("国际"), INTERCONTINENTAL("洲际");

    companion object {
        private val greaterChina = setOf("CN", "HK", "MO", "TW")

        private fun inferRegion(a: AirportRef): String? =
            Airports.byCode[a.code]?.region ?: when (a.timeZoneID) {
                "Asia/Shanghai", "Asia/Urumqi", "Asia/Chongqing", "Asia/Harbin" -> "CN"
                "Asia/Hong_Kong" -> "HK"
                "Asia/Macau" -> "MO"
                "Asia/Taipei" -> "TW"
                else -> null
            }

        /** 规则与 Mac 版小组件一致：同一国家=国内；内地与港澳台之间=地区；跨大洲=洲际；其余=国际 */
        fun of(a: AirportRef, b: AirportRef): RouteKind {
            val ra = inferRegion(a) ?: return INTERNATIONAL
            val rb = inferRegion(b) ?: return INTERNATIONAL
            return when {
                ra == rb -> DOMESTIC
                ra in greaterChina && rb in greaterChina -> REGIONAL
                Airports.continent(ra, a.code) != Airports.continent(rb, b.code) -> INTERCONTINENTAL
                else -> INTERNATIONAL
            }
        }

        fun of(a: String, b: String): RouteKind = of(AirportRef(a), AirportRef(b))
    }
}

@Serializable
data class Watched(
    val flight: Flight,
    val track: List<TrackPoint> = emptyList(),
    val addedAt: String? = null,
    val lastError: String? = null,
) {
    val id: String get() = flight.key
}

/** 飞常准附加信息，字段来自 2026-11-28 真实返回；时间是 ISO（UTC），都可能为空 */
@Serializable
data class FlightExtra(
    val aircraftName: String? = null,
    val aircraftAgeYears: Double? = null,
    val distanceKm: Double? = null,
    val durationMinutes: Double? = null,
    val checkInClose: String? = null,
    val boardingStart: String? = null,
    val boardingEnd: String? = null,
    val premiumCheckIn: String? = null,
    val entrance: String? = null,
    val departureStand: String? = null,
    val arrivalStand: String? = null,
    val departureBridge: String? = null,
    val arrivalBridge: String? = null,
    val delayReason: String? = null,
    val stopover: String? = null,
    val departureWeather: AirportWeather? = null,
    val arrivalWeather: AirportWeather? = null,
    val airlinePhone: String? = null,
    val departureAirportPhone: String? = null,
    val arrivalAirportPhone: String? = null,
    val gateOut: String? = null,
    val gateIn: String? = null,
    val exitTime: String? = null,
    val cancelTime: String? = null,
)

@Serializable
data class AirportWeather(val summary: String, val tempHigh: String? = null, val tempLow: String? = null) {
    val text: String get() = if (tempHigh != null && tempLow != null) "$summary $tempLow~$tempHigh°C" else summary
}

@Serializable
data class WeatherDay(val date: String, val summary: String, val tempLow: String? = null, val tempHigh: String? = null)

/** 云端 /api/app/latest：Google Drive 里最新的安装包 */
@Serializable
data class AppRelease(
    val versionCode: Long,
    val versionName: String,
    val size: Long? = null,
    val sha256: String? = null,
    val name: String? = null,
)

@Serializable
data class MailFlight(
    val id: String,
    val flightNo: String,
    val date: String,
    val dep: String? = null,
    val arr: String? = null,
    val subject: String? = null,
    val from: String? = null,
    val receivedAt: String? = null,
    val source: String? = null,
)

@Serializable
data class CloudStatus(
    val hasVariFlightKey: Boolean,
    val pushEnabled: Boolean,
    val callsToday: Int,
    val dailyCallLimit: Int,
    val pollMinutes: Int,
    val watchedCount: Int,
    val lastCron: Cron? = null,
) {
    @Serializable
    data class Cron(val at: String, val checked: Int, val refreshed: Int, val errors: List<String> = emptyList())
}

fun parseInstant(s: String): Instant? = runCatching { Instant.parse(s) }.getOrNull()
