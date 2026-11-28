package app.flightdesk.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 航司标志与所属联盟。数据来自 soaring-symbols，经自己的 FlightDesk 云端公开接口取：
 * /airlines.json（目录，每天更新一次）、/airline/MU.svg、/alliance/skyteam.svg。
 * SVG 下载后存在 app 私有目录；画成带白色圆角底的小图，深色标志在深色背景上也看得清。
 * App 界面和桌面小组件共用。
 */
object AirlineBrands {
    @Serializable data class Airline(val name: String, val slug: String, val color: String? = null, val alliance: String? = null)
    @Serializable data class Alliance(val name: String, val zh: String)
    @Serializable data class Index(val airlines: Map<String, Airline> = emptyMap(), val alliances: Map<String, Alliance> = emptyMap())

    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val bitmaps = LruCache<String, Bitmap>(64)
    private val lock = Mutex()
    @Volatile private var index: Index? = null

    /** 航班号前两位就是航司二字码（MU5101 → MU） */
    fun code(flightNo: String) = flightNo.uppercase().take(2)

    suspend fun airline(context: Context, flightNo: String): Airline? = index(context).airlines[code(flightNo)]

    suspend fun alliance(context: Context, flightNo: String): Pair<String, Alliance>? {
        val idx = index(context)
        val slug = idx.airlines[code(flightNo)]?.alliance ?: return null
        return idx.alliances[slug]?.let { slug to it }
    }

    /** 航司图标（白色圆角底），没有该航司标志时返回 null */
    suspend fun airlineIcon(context: Context, flightNo: String, sizePx: Int): Bitmap? {
        val c = code(flightNo)
        if (index(context).airlines[c] == null) return null
        return icon(context, "airline", c, sizePx)
    }

    suspend fun allianceIcon(context: Context, slug: String, sizePx: Int): Bitmap? = icon(context, "alliance", slug, sizePx)

    // ───────── 内部 ─────────

    private suspend fun index(context: Context): Index = withContext(Dispatchers.IO) {
        index?.let { return@withContext it }
        lock.withLock {
            index?.let { return@withLock it }
            val file = File(dir(context), "airlines.json")
            val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 86_400_000
            if (!fresh) download("airlines.json")?.let { file.writeBytes(it) }
            val idx = runCatching { CloudApi.JSON.decodeFromString(Index.serializer(), file.readText()) }.getOrNull()
            if (idx != null) index = idx
            idx ?: Index()
        }
    }

    private val fileLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private suspend fun icon(context: Context, kind: String, key: String, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$kind/$key@$sizePx"
        bitmaps.get(cacheKey)?.let { return@withContext it }
        // 同一个图标可能被好几张卡片同时要：按文件加锁，先写临时文件再改名，别读到写了一半的文件
        fileLocks.getOrPut("$kind/$key") { Mutex() }.withLock {
            bitmaps.get(cacheKey)?.let { return@withLock it }
            val file = File(dir(context), "$kind-$key.svg")
            if (!file.exists()) {
                val bytes = download("$kind/$key.svg") ?: return@withLock null
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeBytes(bytes)
                tmp.renameTo(file)
            }
            val bmp = runCatching { render(SVG.getFromString(file.readText()), sizePx) }.getOrNull()
            if (bmp == null) { file.delete(); return@withLock null }   // 坏文件删掉，下次重新下载
            bitmaps.put(cacheKey, bmp)
            bmp
        }
    }

    /** SVG → 白色圆角底的方形小图（内边距 14%） */
    private fun render(svg: SVG, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val r = sizePx * 0.26f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val pad = sizePx * 0.14f
        svg.setDocumentWidth("100%")
        svg.setDocumentHeight("100%")
        canvas.save()
        canvas.translate(pad, pad)
        svg.renderToCanvas(canvas, RectF(0f, 0f, sizePx - 2 * pad, sizePx - 2 * pad))
        canvas.restore()
        return bmp
    }

    private fun download(path: String): ByteArray? {
        val base = FlightRepo.config.value.url.trim().trimEnd('/')
        if (base.isEmpty()) return null
        return runCatching {
            client.newCall(Request.Builder().url("$base/$path").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        }.getOrNull()
    }

    private fun dir(context: Context) = File(context.filesDir, "brands").apply { mkdirs() }
}
