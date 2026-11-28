package app.flightdesk.push

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import app.flightdesk.data.FlightRepo
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * FCM 推送的入口。在 Application.onCreate 里、FlightRepo.init 之后调用一次 [start]。
 *
 * 没有 google-services.json 时（构建脚本不会应用 google-services 插件）FirebaseApp 不会初始化，
 * 这里会直接跳过，app 其他功能照常；推送仍然走 ntfy。
 */
object PushSetup {
    private const val TAG = "FlightDeskPush"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** FCM 是否可用（打包时带了 google-services.json） */
    fun isAvailable(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    fun start(context: Context) {
        val app = context.applicationContext
        Notifications.ensureChannel(app)
        if (!isAvailable(app)) {
            Log.i(TAG, "没有 google-services.json，跳过 FCM")
            return
        }
        // 云端地址 / 口令填好或改动后，把当前 token 注册上去
        scope.launch {
            FlightRepo.config
                .filter { it.isComplete }
                .distinctUntilChanged()
                .collect { runCatching { registerCurrentToken(app) }.onFailure { Log.w(TAG, "注册设备失败", it) } }
        }
    }

    /** 取当前 FCM token 并注册到云端（已注册过的相同 token + 地址会跳过） */
    suspend fun registerCurrentToken(context: Context) {
        if (!isAvailable(context)) return
        val token = FirebaseMessaging.getInstance().token.await()
        DeviceRegistrar.register(context, token)
    }

    /** Android 13+ 需要运行时申请通知权限；返回 true 表示还没授权，界面应调用权限申请 */
    fun needsNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    // ───── 三星"休眠应用"：被休眠后 FCM 也可能收不到，引导用户加进"永不休眠的应用" ─────

    val isSamsung: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /**
     * 打开三星的"永不休眠的应用"列表（设置 → 电池 → 后台使用限制）。
     * 三星开发者文档给的 intent；打不开时退回系统的电池优化设置页。
     */
    fun openNeverSleepingApps(context: Context) {
        val samsung = Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY")
            .setPackage("com.samsung.android.lool")
            .putExtra("activity_type", 2)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(samsung) }.onFailure { runCatching { context.startActivity(fallback) } }
    }
}
