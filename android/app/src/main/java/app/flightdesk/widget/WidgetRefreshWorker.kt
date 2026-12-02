package app.flightdesk.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.flightdesk.data.FlightRepo
import java.util.concurrent.TimeUnit

/**
 * 每 15 分钟（系统允许的最短间隔）从云端拉一次关注列表并刷新小组件。
 * 只读云端，不花飞常准额度；航班变化的即时提醒由云端通过 ntfy 推送，不依赖这里。
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        FlightRepo.init(applicationContext)
        FlightRepo.sync()
        FlightWidget.refreshAll(applicationContext)
        // 没网同步失败时也按本地缓存检查一次常驻通知（到点出现 / 起飞后收起）
        app.flightdesk.push.PinnedFlight.update(applicationContext, FlightRepo.watched.value)
        // Google Drive 里有新版时提醒（每 6 小时最多查一次）
        runCatching { app.flightdesk.update.AppUpdate.checkInBackground(applicationContext) }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("widget-refresh", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
