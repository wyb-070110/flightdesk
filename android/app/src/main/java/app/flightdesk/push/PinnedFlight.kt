package app.flightdesk.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.flightdesk.MainActivity
import app.flightdesk.R
import app.flightdesk.data.Flight
import app.flightdesk.data.Phase
import app.flightdesk.data.Watched
import app.flightdesk.data.parseInstant
import app.flightdesk.util.TimeFmt
import java.time.Duration
import java.time.Instant

/**
 * 起飞前 2 小时的常驻通知：锁屏 / 通知栏一眼看到值机柜台、入口、登机口和起飞倒计时。
 * - 出现：云端在起飞前 2 小时发 FCM 信号；手机每 15 分钟的后台同步也会检查（兜底）
 * - 更新：每次同步到新数据（登机口公布、延误……）就刷新内容；倒计时由系统自己走，不耗电
 * - 消失：飞机起飞 / 取消 / 取消关注；或者计划起飞后 1 小时还没新数据，系统自动收起
 * 安卓 16+ 会把它请求成"实时更新"（三星 One UI 8 的 Now Bar），不支持的系统就是普通常驻通知。
 */
object PinnedFlight {
    private const val CHANNEL = "pinned_flight"
    private const val NOTIF_ID = 4201
    private val WINDOW: Duration = Duration.ofHours(2)

    /** 挑出要常驻的航班：还没起飞、起飞时间在 2 小时内（或已过但还没起飞，比如延误中）的最早一班 */
    fun pick(list: List<Watched>, now: Instant = Instant.now()): Flight? = list.map { it.flight }
        .filter { it.phase != Phase.DEPARTED && it.phase != Phase.ARRIVED && it.phase != Phase.CANCELLED }
        .mapNotNull { f -> f.departure.best?.let { f to it } }
        .filter { (_, dep) -> dep.isAfter(now.minus(Duration.ofHours(1))) && !dep.isAfter(now.plus(WINDOW)) }
        .minByOrNull { (_, dep) -> dep }?.first

    /** 通知文字（纯函数，方便测试）：标题、折叠时一行、展开后几行 */
    data class Content(val title: String, val summary: String, val lines: List<String>)

    fun content(f: Flight): Content {
        val zone = f.origin.zone
        val dep = f.departure.best
        val delayed = TimeFmt.delayText(f.departure.delayMinutes)
        val title = buildString {
            append(f.flightNo).append(" · ").append(TimeFmt.hm(dep, zone)).append(" 起飞")
            if (delayed != null) append("（").append(delayed).append("）")
        }
        val e = f.extra
        val lines = buildList {
            f.checkInCounters?.let { add("值机柜台 $it" + (e?.premiumCheckIn?.let { p -> " · 头等/公务 $p" } ?: "")) }
            e?.entrance?.let { add("建议入口 $it") }
            add(f.boardingGate?.let { "登机口 $it" } ?: "登机口待公布")
            val times = listOfNotNull(
                e?.checkInClose?.let(::parseInstant)?.let { "值机截止 ${TimeFmt.hm(it, zone)}" },
                e?.boardingStart?.let(::parseInstant)?.let { "开始登机 ${TimeFmt.hm(it, zone)}" },
            )
            if (times.isNotEmpty()) add(times.joinToString(" · "))
            add("${f.origin.displayName}${f.origin.terminal?.let { " $it" } ?: ""} → ${f.destination.displayName}")
        }
        val summary = listOfNotNull(
            f.checkInCounters?.let { "值机 $it" },
            e?.entrance?.let { "入口 $it" },
            f.boardingGate?.let { "登机口 $it" },
        ).joinToString(" · ").ifEmpty { "登机口待公布" }
        return Content(title, summary, lines)
    }

    /** 根据最新的关注列表显示 / 更新 / 收起常驻通知 */
    fun update(context: Context, list: List<Watched>, now: Instant = Instant.now()) {
        val nm = NotificationManagerCompat.from(context)
        val f = pick(list, now)
        if (f == null) {
            nm.cancel(NOTIF_ID)
            return
        }
        ensureChannel(context)
        val dep = f.departure.best ?: return
        val c = content(f)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_FLIGHT_ID, f.key)
        val pi = PendingIntent.getActivity(context, NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_plane)
            .setContentTitle(c.title)
            .setContentText(c.summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(c.lines.joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)   // 锁屏上直接显示内容
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(dep.toEpochMilli())
            .setUsesChronometer(true)
            .setChronometerCountDown(true)                       // 系统自己倒数到起飞
            .setTimeoutAfter(Duration.between(now, dep.plus(Duration.ofHours(1))).toMillis().coerceAtLeast(60_000))
            .setContentIntent(pi)
            .build()
        // 安卓 16+ "实时更新"（三星 Now Bar）：请求把这条常驻通知提升显示
        n.extras.putBoolean("android.requestPromotedOngoing", true)
        runCatching { nm.notify(NOTIF_ID, n) }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "起飞前常驻信息", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "起飞前 2 小时常驻显示值机柜台、入口、登机口和倒计时"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
    }
}
