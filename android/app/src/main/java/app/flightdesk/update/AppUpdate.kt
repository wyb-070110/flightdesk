package app.flightdesk.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.flightdesk.MainActivity
import app.flightdesk.R
import app.flightdesk.data.AppRelease
import app.flightdesk.data.CloudException
import app.flightdesk.data.FlightRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * 自动更新：云端从 Google Drive「FlightDesk 安装包」文件夹找最新版，手机比对版本号，
 * 有新版就发通知；点通知（或设置里点"下载并安装"）→ 下载 → 核对 SHA-256 和签名 → 系统安装界面。
 * 安卓规定非应用商店的 app 每次安装都要你在系统界面点一下"更新"，这一步省不掉。
 */
object AppUpdate {
    private const val CHANNEL = "app_update"
    private const val NOTIF_ID = 4301
    private const val PREFS = "app_update"
    private const val CHECK_EVERY_MS = 6 * 3600_000L

    fun currentVersionCode(ctx: Context): Long = packageInfo(ctx).let {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
    }

    fun currentVersionName(ctx: Context): String = packageInfo(ctx).versionName ?: "?"

    private fun packageInfo(ctx: Context): PackageInfo = ctx.packageManager.getPackageInfo(ctx.packageName, 0)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 查云端最新版；比当前新才返回 */
    suspend fun check(ctx: Context): AppRelease? {
        val latest = FlightRepo.latestApp()
        prefs(ctx).edit().putLong("lastCheck", System.currentTimeMillis()).apply()
        return latest.takeIf { it.versionCode > currentVersionCode(ctx) }
    }

    /** 后台定时检查（每 6 小时最多一次）；同一个新版本只通知一次 */
    suspend fun checkInBackground(ctx: Context) {
        val p = prefs(ctx)
        if (System.currentTimeMillis() - p.getLong("lastCheck", 0) < CHECK_EVERY_MS) return
        val rel = runCatching { check(ctx) }.getOrNull() ?: return
        if (p.getLong("notified", 0) == rel.versionCode) return
        // 先在后台下载好（经云端从 Drive 转发 6 MB 要十几到三十秒），点通知就能直接装
        val ready = downloaded(ctx, rel) != null || runCatching { download(ctx, rel) }.isSuccess
        notifyNewVersion(ctx, rel, ready)
        p.edit().putLong("notified", rel.versionCode).apply()
    }

    private fun notifyNewVersion(ctx: Context, rel: AppRelease, ready: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "应用更新", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Google Drive 里有新版 FlightDesk 时提醒"
            })
        }
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_UPDATE, true)
        val pi = PendingIntent.getActivity(ctx, NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_plane)
            .setContentTitle("FlightDesk 有新版本 ${rel.versionName}")
            .setContentText(if (ready) "已在后台下载好，点一下安装" else "当前 ${currentVersionName(ctx)}，点一下下载并安装")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n) }
    }

    /** 能不能装：没允许"安装未知应用"时返回 false，并打开对应的系统设置页 */
    fun ensureInstallAllowed(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls()) return true
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return false
    }

    /** 下载安装的各个阶段，给界面显示用 */
    sealed interface Step {
        data object Connecting : Step
        data class Downloading(val done: Long, val total: Long) : Step
        data object Verifying : Step
        data object WaitingForInstaller : Step
    }

    private fun apkFile(ctx: Context, rel: AppRelease) = File(File(ctx.cacheDir, "update"), "FlightDesk-v${rel.versionCode}.apk")

    /** 之前已经完整下载好的安装包（大小对得上才算） */
    fun downloaded(ctx: Context, rel: AppRelease): File? =
        apkFile(ctx, rel).takeIf { it.isFile && it.length() > 0 && (rel.size == null || it.length() == rel.size) }

    /** 下载到缓存（先写临时文件，完整了再改名）；旧版本的安装包顺手删掉 */
    suspend fun download(ctx: Context, rel: AppRelease, onStep: (Step) -> Unit = {}): File = withContext(Dispatchers.IO) {
        downloaded(ctx, rel)?.let { return@withContext it }
        val f = apkFile(ctx, rel)
        f.parentFile?.apply { mkdirs(); listFiles()?.filter { it.name != f.name }?.forEach { it.delete() } }
        val tmp = File(f.path + ".part")
        onStep(Step.Connecting)
        FlightRepo.downloadApp(rel.versionCode, tmp, rel.size) { done, total -> onStep(Step.Downloading(done, total)) }
        if (rel.size != null && tmp.length() != rel.size) { tmp.delete(); throw CloudException("下载不完整，请重试") }
        if (!tmp.renameTo(f)) throw CloudException("保存安装包失败")
        f
    }

    /** 下载（已下载好就跳过）→ 核对 → 交给系统安装 */
    suspend fun downloadAndInstall(ctx: Context, rel: AppRelease, onStep: (Step) -> Unit = {}) {
        val apk = download(ctx, rel, onStep)
        onStep(Step.Verifying)
        withContext(Dispatchers.IO) {
            rel.sha256?.let { want ->
                if (!sha256(apk).equals(want, ignoreCase = true)) { apk.delete(); throw CloudException("下载的安装包校验不对，请重试") }
            }
            if (!sameSigner(ctx, apk)) { apk.delete(); throw CloudException("安装包签名和当前 app 不一致，已停止安装") }
        }
        install(ctx, apk)
        onStep(Step.WaitingForInstaller)
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures
        return sigs.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun sameSigner(ctx: Context, apk: File): Boolean {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val mine = signerDigests(ctx.packageManager.getPackageInfo(ctx.packageName, flag))
        val theirs = signerDigests(ctx.packageManager.getPackageArchiveInfo(apk.path, flag))
        return mine.isNotEmpty() && mine == theirs
    }

    private fun install(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val result = Intent(ctx, InstallResultReceiver::class.java).setPackage(ctx.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, result, flags).intentSender)
        }
    }
}

/** 系统安装器回报：需要你确认时弹出系统界面；失败时提示原因 */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit   // 装好后 app 会被系统重启
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "未知原因"
                Toast.makeText(context, "更新没有装上：$msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}
