package app.flightdesk.sms

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.flightdesk.data.Airports
import app.flightdesk.data.FlightRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 短信导入：收到出票 / 行程短信时识别出航班，交给云端放进"待确认"，你在首页点一下就关注。
 * - 只在设置里打开后才工作；短信原文不出手机，只上传航班号、日期、起降地和一行摘要
 * - 没网时先存在本地，联网后由 WorkManager 补传
 * - 已经上传过的航班记在本地，不会重复上传（你点了"忽略"也不会再出现）
 */
object SmsImport {
    private const val PREFS = "sms_import"
    private const val SCAN_DAYS = 60L
    private val JSON = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Pending(
        val flightNo: String,
        val date: String,
        val dep: String? = null,
        val arr: String? = null,
        val subject: String,
        val from: String? = null,
        val receivedAt: String,
    ) {
        val id get() = "${flightNo}_$date"
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context) = prefs(ctx).getBoolean("enabled", false)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("enabled", on).apply()

    val PERMISSIONS = arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
    fun hasPermission(ctx: Context) = PERMISSIONS.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    @Volatile private var citiesCache: Cities? = null
    private fun cities(ctx: Context): Cities = citiesCache ?: run {
        Airports.init(ctx)
        Cities(Airports.byCode.filterValues { it.region in setOf("CN", "HK", "MO", "TW") }.mapValues { it.value.name })
            .also { citiesCache = it }
    }

    /** 识别一条短信；有新航班就放进上传队列。返回识别到的（还没上传过的、没过期的）航班数 */
    fun handle(ctx: Context, sender: String?, body: String, atMillis: Long): Int {
        val found = collect(ctx, sender, body, atMillis)
        if (found.isEmpty()) return 0
        enqueue(ctx, found)
        scheduleUpload(ctx)
        return found.size
    }

    private fun collect(ctx: Context, sender: String?, body: String, atMillis: Long, skipSent: Boolean = true): List<Pending> {
        val zone = ZoneId.systemDefault()
        val received = Instant.ofEpochMilli(atMillis).atZone(zone).toLocalDate()
        val earliest = LocalDate.now(zone).minusDays(1)
        val sent = prefs(ctx).getStringSet("sent", emptySet()).orEmpty()
        return SmsParser.parse(body, sender, received, cities(ctx))
            .filter { !LocalDate.parse(it.date).isBefore(earliest) && (!skipSent || "${it.flightNo}_${it.date}" !in sent) }
            .map {
                Pending(it.flightNo, it.date, it.dep, it.arr, it.summary.take(150), sender?.take(40), Instant.ofEpochMilli(atMillis).toString())
            }
    }

    @Synchronized
    private fun enqueue(ctx: Context, items: List<Pending>) {
        val all = (pending(ctx) + items).associateBy { it.id }.values.toList()
        prefs(ctx).edit().putString("pending", JSON.encodeToString(ListSerializer(Pending.serializer()), all)).apply()
    }

    private fun pending(ctx: Context): List<Pending> =
        runCatching { JSON.decodeFromString(ListSerializer(Pending.serializer()), prefs(ctx).getString("pending", "[]")!!) }.getOrDefault(emptyList())

    /** 把队列交给云端；成功后记为已上传。返回云端新加入待确认的数量 */
    suspend fun upload(ctx: Context): Int {
        val list = pending(ctx)
        if (list.isEmpty()) return 0
        FlightRepo.init(ctx)
        val added = FlightRepo.submitFound(list.map { p ->
            mapOf(
                "flightNo" to p.flightNo, "date" to p.date, "dep" to p.dep, "arr" to p.arr,
                "subject" to p.subject, "from" to p.from, "receivedAt" to p.receivedAt, "source" to "sms",
            )
        })
        synchronized(this) {
            val done = list.map { it.id }.toSet()
            val left = pending(ctx).filterNot { it.id in done }
            val sent = prefs(ctx).getStringSet("sent", emptySet()).orEmpty() + done
            prefs(ctx).edit()
                .putString("pending", JSON.encodeToString(ListSerializer(Pending.serializer()), left))
                .putStringSet("sent", sent.toList().takeLast(300).toSet())
                .apply()
        }
        runCatching { FlightRepo.sync() }
        return added
    }

    private fun scheduleUpload(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<SmsUploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("sms-upload", ExistingWorkPolicy.REPLACE, req)
    }

    data class ScanResult(val found: Int, val added: Int)

    /** 扫描最近 60 天收件箱（打开功能时、或在设置里手动点） */
    suspend fun scanInbox(ctx: Context): ScanResult = withContext(Dispatchers.IO) {
        if (!hasPermission(ctx)) return@withContext ScanResult(0, 0)
        val since = System.currentTimeMillis() - SCAN_DAYS * 86_400_000
        val found = mutableListOf<Pending>()
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val body = c.getString(1) ?: continue
                found += collect(ctx, c.getString(0), body, c.getLong(2), skipSent = false)
            }
        }
        val all = found.distinctBy { it.id }
        val sent = prefs(ctx).getStringSet("sent", emptySet()).orEmpty()
        val fresh = all.filterNot { it.id in sent }
        if (fresh.isEmpty()) return@withContext ScanResult(all.size, 0)
        enqueue(ctx, fresh)
        val added = runCatching { upload(ctx) }.getOrElse { scheduleUpload(ctx); 0 }
        ScanResult(all.size, added)
    }
}

/** 系统收到短信时调用（长短信会拆成几段，按发件人拼回去） */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!SmsImport.isEnabled(context)) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        parts.groupBy { it.originatingAddress }.forEach { (sender, msgs) ->
            runCatching {
                SmsImport.handle(context, sender, msgs.joinToString("") { it.messageBody.orEmpty() }, msgs.first().timestampMillis)
            }
        }
    }
}

class SmsUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        runCatching { SmsImport.upload(applicationContext) }.fold({ Result.success() }, { if (runAttemptCount < 5) Result.retry() else Result.failure() })
}
