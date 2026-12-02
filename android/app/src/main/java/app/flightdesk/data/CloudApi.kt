package app.flightdesk.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 云端出错时给界面看的中文信息 */
class CloudException(message: String, val status: Int = 0) : IOException(message)

/** FlightDesk 云端（Cloudflare Worker）客户端，接口见 cloud/flightdesk-worker/README.md */
class CloudApi(baseUrl: String, private val token: String) {
    private val base = baseUrl.trim().trimEnd('/').toHttpUrlOrNull()
        ?: throw CloudException("云端地址格式不对")

    @Serializable private data class FlightList(val flights: List<Flight>)
    @Serializable private data class WatchedList(val flights: List<Watched>)
    @Serializable private data class WeatherList(val days: List<WeatherDay>)
    @Serializable private data class MailList(val flights: List<MailFlight>)
    @Serializable private data class ApiError(val error: String)

    suspend fun status(): CloudStatus = get("api/status")
    suspend fun watched(): List<Watched> = get<WatchedList>("api/flights").flights
    suspend fun searchByNumber(fnum: String, date: String): List<Flight> =
        get<FlightList>("api/search", "fnum" to fnum, "date" to date).flights
    suspend fun searchByRoute(dep: String, arr: String, date: String): List<Flight> =
        get<FlightList>("api/search", "dep" to dep, "arr" to arr, "date" to date).flights
    suspend fun weather(airport: String): List<WeatherDay> = get<WeatherList>("api/weather", "airport" to airport).days

    /** 关注：把刚查到的完整数据交给云端，省一次飞常准查询 */
    suspend fun add(flight: Flight): Watched =
        send("POST", "api/flights", buildJsonObject { put("flight", JSON.encodeToJsonElement(flight)) })
    suspend fun remove(id: String) { send<JsonObject>("DELETE", "api/flights/$id", null) }
    suspend fun refresh(id: String): Watched = send("POST", "api/flights/$id/refresh", null)

    suspend fun mail(): List<MailFlight> = get<MailList>("api/mail").flights
    suspend fun resolveMail(id: String, accept: Boolean) {
        send<JsonObject>("POST", "api/mail/$id/${if (accept) "accept" else "ignore"}", null)
    }
    /** 短信识别到的航班交给云端（和 Gmail 脚本同一个接口），返回新加入待确认的数量 */
    @Serializable private data class Added(val added: Int = 0)
    suspend fun submitMail(items: List<Map<String, String?>>): Int {
        val body = buildJsonObject {
            put("flights", kotlinx.serialization.json.JsonArray(items.map { m ->
                buildJsonObject { m.forEach { (k, v) -> if (v != null) put(k, v) } }
            }))
        }
        return send<Added>("POST", "api/mail", body).added
    }
    /** 自动更新：最新版信息 / 下载安装包到 dest（onProgress 0..1） */
    suspend fun latestApp(): AppRelease = get("api/app/latest")
    /** onProgress(已下载字节, 总字节)：收到响应头时先回调一次 (0, total)，之后每 64 KB 一次 */
    suspend fun downloadApp(versionCode: Long, dest: java.io.File, size: Long?, onProgress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegments("api/app/apk").addQueryParameter("v", versionCode.toString()).build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        val resp = try { CLIENT.newCall(req).execute() } catch (e: IOException) { throw CloudException("下载失败：${e.message ?: "网络错误"}") }
        resp.use {
            if (!it.isSuccessful) {
                val msg = runCatching { JSON.decodeFromString<ApiError>(it.body?.string().orEmpty()).error }.getOrNull()
                throw CloudException(msg ?: "下载失败 ${it.code}", it.code)
            }
            val body = it.body ?: throw CloudException("下载失败：没有内容")
            val total = body.contentLength().takeIf { n -> n > 0 } ?: size ?: -1L
            onProgress(0, total)
            body.byteStream().use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
        }
    }

    suspend fun testPush() { send<JsonObject>("POST", "api/test-push", null) }

    // ───────── 网络 ─────────

    private suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String>): T {
        val url = base.newBuilder().addPathSegments(path).apply { query.forEach { addQueryParameter(it.first, it.second) } }.build()
        return execute(Request.Builder().url(url).get())
    }

    private suspend inline fun <reified T> send(method: String, path: String, body: JsonObject?): T {
        val url = base.newBuilder().addPathSegments(path).build()
        val rb = (body?.toString() ?: "").toRequestBody("application/json".toMediaType())
        return execute(Request.Builder().url(url).method(method, if (method == "DELETE" && body == null) null else rb))
    }

    private suspend inline fun <reified T> execute(builder: Request.Builder): T = withContext(Dispatchers.IO) {
        val req = builder.header("Authorization", "Bearer $token").build()
        val resp = try {
            CLIENT.newCall(req).execute()
        } catch (e: IOException) {
            throw CloudException("连不上云端：${e.message ?: "网络错误"}")
        }
        resp.use {
            val text = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                val msg = runCatching { JSON.decodeFromString<ApiError>(text).error }.getOrNull()
                throw CloudException(
                    when (it.code) {
                        401 -> "云端口令不对"
                        else -> msg ?: "云端错误 ${it.code}"
                    },
                    it.code,
                )
            }
            JSON.decodeFromString<T>(text)
        }
    }

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
        private val CLIENT = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
