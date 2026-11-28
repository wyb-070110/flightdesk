package app.flightdesk.util

import app.flightdesk.data.Flight
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** 时间格式化，一律按机场当地时区 */
object TimeFmt {
    private val HM = DateTimeFormatter.ofPattern("HH:mm")
    private val DATE_LABEL = DateTimeFormatter.ofPattern("M/d EEE", Locale.CHINA)
    private val MD = DateTimeFormatter.ofPattern("M/d")

    /** "13:30"，空值为 "--" */
    fun hm(t: Instant?, zone: ZoneId): String = t?.atZone(zone)?.format(HM) ?: "--"

    /** "13:30" 或跨天时 "00:40 +1"（相对 base 的当地日期） */
    fun hm(t: Instant?, zone: ZoneId, base: Instant?, baseZone: ZoneId): String {
        if (t == null) return "--"
        val off = dayOffset(t, zone, base, baseZone)
        return if (off == 0) hm(t, zone) else "${hm(t, zone)} ${if (off > 0) "+" else ""}$off"
    }

    /** 当地日期相差几天（跨日界线可能为负） */
    fun dayOffset(t: Instant?, zone: ZoneId, base: Instant?, baseZone: ZoneId): Int {
        if (t == null || base == null) return 0
        return ChronoUnit.DAYS.between(base.atZone(baseZone).toLocalDate(), t.atZone(zone).toLocalDate()).toInt()
    }

    /** "11/28 周六" */
    fun dateLabel(t: Instant?, zone: ZoneId): String = t?.atZone(zone)?.format(DATE_LABEL) ?: "--"
    fun dateLabel(d: LocalDate): String = d.format(DATE_LABEL)
    fun md(t: Instant?, zone: ZoneId): String = t?.atZone(zone)?.format(MD) ?: "--"

    /** "2h15m" */
    fun duration(from: Instant?, to: Instant?): String? {
        if (from == null || to == null || !to.isAfter(from)) return null
        val m = Duration.between(from, to).toMinutes()
        return if (m >= 60) "${m / 60}h${(m % 60).toString().padStart(2, '0')}m" else "${m}m"
    }

    /** 两地时差，如 "+5h"、"-8h"；相同返回 null */
    fun zoneDiff(f: Flight, at: Instant = f.departure.best ?: Instant.now()): String? {
        val a = f.origin.zone.rules.getOffset(at).totalSeconds
        val b = f.destination.zone.rules.getOffset(at).totalSeconds
        val diff = (b - a) / 60
        if (diff == 0) return null
        val h = diff / 60
        val m = abs(diff % 60)
        val sign = if (diff > 0) "+" else "-"
        return if (m == 0) "$sign${abs(h)}h" else "$sign${abs(h)}h${m}m"
    }

    /** "1 小时 17 分钟"、"59 分钟"、"30 秒" */
    fun span(d: Duration): String {
        val total = d.seconds.coerceAtLeast(0)
        val days = total / 86400
        val h = total / 3600
        val m = (total % 3600) / 60
        return when {
            // 超过 2 天就按天说，"1113 小时"没人看得懂
            days >= 2 -> "$days 天 ${(total % 86400) / 3600} 小时"
            h > 0 -> "$h 小时 $m 分钟"
            m > 0 -> "$m 分钟"
            else -> "${total} 秒"
        }
    }

    /** "3 分钟前" */
    fun relative(t: Instant?, now: Instant = Instant.now()): String {
        if (t == null) return "从未"
        val s = Duration.between(t, now).seconds
        return when {
            s < 60 -> "刚刚"
            s < 3600 -> "${s / 60} 分钟前"
            s < 86400 -> "${s / 3600} 小时前"
            else -> "${s / 86400} 天前"
        }
    }

    /** 延误文字："晚 35 分"；准点或提前返回 null */
    fun delayText(minutes: Int?): String? = minutes?.takeIf { it >= 5 }?.let {
        if (it >= 60) "晚 ${it / 60} 小时 ${it % 60} 分" else "晚 $it 分"
    }
}

/** 一句话说明航班现在的情况，列表和小组件共用 */
fun Flight.situation(now: Instant = Instant.now()): String {
    val dep = departure.best
    val arr = arrival.best
    return when (phase) {
        app.flightdesk.data.Phase.CANCELLED -> "航班已取消"
        app.flightdesk.data.Phase.ARRIVED -> baggageClaim?.let { "行李转盘 $it" } ?: "已到达"
        app.flightdesk.data.Phase.DEPARTED ->
            if (arr != null && arr.isAfter(now)) "距落地 ${TimeFmt.span(Duration.between(now, arr))}" else "飞行中"
        else -> {
            val gate = boardingGate?.let { "登机口 $it" }
            val left = if (dep != null && dep.isAfter(now)) "距起飞 ${TimeFmt.span(Duration.between(now, dep))}" else null
            listOfNotNull(gate, left).joinToString(" · ").ifEmpty { phase.label }
        }
    }
}
