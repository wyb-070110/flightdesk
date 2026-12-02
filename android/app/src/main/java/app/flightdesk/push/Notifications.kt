package app.flightdesk.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.flightdesk.MainActivity
import app.flightdesk.R

/** 航班变化通知（高重要性：会弹横幅、锁屏可见） */
object Notifications {
    const val CHANNEL_FLIGHT = "flight_changes"
    const val CHANNEL_MAIL = "mail_flights"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_FLIGHT, "航班变化", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "延误、登机口、值机柜台、行李转盘、前序航班等变化"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MAIL, "邮件 / 短信里发现的航班", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Gmail 出票邮件或出票短信里识别到的新航班，等你确认关注"
            },
        )
    }

    /** 弹一条通知；点击打开 app，flightId 不为空时直接进该航班详情 */
    fun show(context: Context, title: String, body: String, flightId: String?, mail: Boolean) {
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { if (!flightId.isNullOrBlank()) putExtra(MainActivity.EXTRA_FLIGHT_ID, flightId) }
        val pi = PendingIntent.getActivity(
            context, (flightId ?: title).hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, if (mail) CHANNEL_MAIL else CHANNEL_FLIGHT)
            .setSmallIcon(R.drawable.ic_plane)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(if (mail) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        // 同一航班的多条变化各自一条，不互相覆盖
        runCatching { NotificationManagerCompat.from(context).notify((title + body).hashCode(), n) }
    }
}
