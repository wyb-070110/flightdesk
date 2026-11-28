package app.flightdesk.data

import java.time.Duration

enum class TransferUrgency(val label: String, val tone: Tone) {
    COMFORTABLE("充足", Tone.GREEN),
    MODERATE("适中", Tone.BLUE),
    TIGHT("紧张", Tone.ORANGE),
    CRITICAL("赶机危险", Tone.RED),
}

data class TransferInfo(
    val layoverMinutes: Long,
    val airportLabel: String,
    val terminalNote: String?,
    val sameAirline: Boolean,
    val crossAirport: Boolean,
    val isInternational: Boolean,
    val urgency: TransferUrgency,
) {
    val durationText: String
        get() {
            if (layoverMinutes <= 0) return "已重叠"
            val h = layoverMinutes / 60
            val m = layoverMinutes % 60
            return when {
                h > 0 && m > 0 -> "${h}h ${m}m"
                h > 0 -> "${h}h"
                else -> "${m}m"
            }
        }

    val titleText: String
        get() = when {
            crossAirport -> "跨机场中转"
            sameAirline && isInternational -> "国际联程中转"
            sameAirline -> "同航司中转"
            isInternational -> "国际自转"
            else -> "中转"
        }
}

object TransferDetector {
    /** 常见同城多机场分组，用于识别同城跨机场中转并排除同城往返 */
    private val cityGroups = mapOf(
        "PEK" to "BJS", "PKX" to "BJS",
        "SHA" to "SHA", "PVG" to "SHA",
        "CTU" to "CTU", "TFU" to "CTU",
        "NRT" to "TYO", "HND" to "TYO",
        "ICN" to "SEL", "GMP" to "SEL",
        "LHR" to "LON", "LGW" to "LON", "STN" to "LON", "LTN" to "LON",
        "JFK" to "NYC", "EWR" to "NYC", "LGA" to "NYC",
        "BKK" to "BKK", "DMK" to "BKK",
        "TPE" to "TPE", "TSA" to "TPE",
        "CDG" to "PAR", "ORY" to "PAR",
    )

    private fun cityKey(code: String): String = cityGroups[code.uppercase()] ?: code.uppercase()

    /**
     * 判断相邻两班航班是否构成中转（遵循 IATA 24 小时标准）：
     * 1. 两班均未取消；
     * 2. 前段到达与后段出发为同一机场（或同城双场）；
     * 3. 排除当天往返（后段目的地与前段出发地不同城）；
     * 4. 计划衔接间隔在 45 分钟 ~ 24 小时之间（实际因延误缩短也会保留并实时告警）。
     */
    fun between(prev: Flight, next: Flight): TransferInfo? {
        if (prev.phase == Phase.CANCELLED || next.phase == Phase.CANCELLED) return null

        val prevOriginCity = cityKey(prev.origin.code)
        val prevDestCode = prev.destination.code.uppercase()
        val nextOriginCode = next.origin.code.uppercase()
        val nextDestCity = cityKey(next.destination.code)

        // 排除 A → B → A 当天往返
        if (prevOriginCity == nextDestCity) return null

        val sameAirport = prevDestCode == nextOriginCode
        val crossAirport = !sameAirport && cityKey(prevDestCode) == cityKey(nextOriginCode)
        if (!sameAirport && !crossAirport) return null

        val plannedArr = prev.arrival.plannedAt ?: prev.arrival.best ?: return null
        val plannedDep = next.departure.plannedAt ?: next.departure.best ?: return null
        val plannedMin = Duration.between(plannedArr, plannedDep).toMinutes()
        if (plannedMin !in 45..(24 * 60)) return null

        // 用最新预计/实际时间动态计算剩余中转时长
        val liveArr = prev.arrival.best ?: plannedArr
        val liveDep = next.departure.best ?: plannedDep
        val liveMin = Duration.between(liveArr, liveDep).toMinutes()

        val sameAirline = prev.flightNo.length >= 2 &&
            next.flightNo.length >= 2 &&
            prev.flightNo.take(2).equals(next.flightNo.take(2), ignoreCase = true)

        val isIntl = prev.routeKind != RouteKind.DOMESTIC || next.routeKind != RouteKind.DOMESTIC

        val urgency = when {
            crossAirport -> when {
                liveMin < 120 -> TransferUrgency.CRITICAL
                liveMin < 180 -> TransferUrgency.TIGHT
                liveMin < 240 -> TransferUrgency.MODERATE
                else -> TransferUrgency.COMFORTABLE
            }
            isIntl -> when {
                liveMin < 75 -> TransferUrgency.CRITICAL
                liveMin < 120 -> TransferUrgency.TIGHT
                liveMin < 180 -> TransferUrgency.MODERATE
                else -> TransferUrgency.COMFORTABLE
            }
            else -> when {
                liveMin < 45 -> TransferUrgency.CRITICAL
                liveMin < 75 -> TransferUrgency.TIGHT
                liveMin < 120 -> TransferUrgency.MODERATE
                else -> TransferUrgency.COMFORTABLE
            }
        }

        val airportLabel = if (crossAirport) {
            "$prevDestCode → $nextOriginCode"
        } else {
            prev.destination.displayName
        }

        val t1 = prev.destination.terminal?.takeIf { it.isNotBlank() }
        val t2 = next.origin.terminal?.takeIf { it.isNotBlank() }
        val terminalNote = when {
            crossAirport -> "需换机场"
            t1 != null && t2 != null && !t1.equals(t2, ignoreCase = true) -> "换航站楼 $t1 → $t2"
            t1 != null && t2 != null -> "同航站楼 $t1"
            else -> null
        }

        return TransferInfo(
            layoverMinutes = liveMin,
            airportLabel = airportLabel,
            terminalNote = terminalNote,
            sameAirline = sameAirline,
            crossAirport = crossAirport,
            isInternational = isIntl,
            urgency = urgency,
        )
    }
}
