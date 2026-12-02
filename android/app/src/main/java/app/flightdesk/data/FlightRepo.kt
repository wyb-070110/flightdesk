package app.flightdesk.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 全局数据仓库。界面只通过它读数据、发操作。
 * 云端是唯一的数据源；本地只缓存最后一次的关注列表，没网时也能看。
 */
object FlightRepo {
    data class Config(val url: String = "", val token: String = "") {
        val isComplete get() = url.isNotBlank() && token.isNotBlank()
    }

    private lateinit var appContext: Context
    private val syncLock = Mutex()

    private val _config = MutableStateFlow(Config())
    private val _watched = MutableStateFlow<List<Watched>>(emptyList())
    private val _mail = MutableStateFlow<List<MailFlight>>(emptyList())
    private val _status = MutableStateFlow<CloudStatus?>(null)
    private val _error = MutableStateFlow<String?>(null)
    private val _syncing = MutableStateFlow(false)
    private val _lastSync = MutableStateFlow<Instant?>(null)

    val config: StateFlow<Config> = _config.asStateFlow()
    /** 关注列表，已排好序：未结束的在前，按起飞时间 */
    val watched: StateFlow<List<Watched>> = _watched.asStateFlow()
    val mail: StateFlow<List<MailFlight>> = _mail.asStateFlow()
    val status: StateFlow<CloudStatus?> = _status.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()
    val lastSync: StateFlow<Instant?> = _lastSync.asStateFlow()

    /** 数据变化后的回调（桌面小组件用来刷新） */
    var onDataChanged: (suspend (Context) -> Unit)? = null

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        val p = prefs()
        _config.value = Config(p.getString("url", "").orEmpty(), p.getString("token", "").orEmpty())
        runCatching {
            val text = cacheFile().readText()
            _watched.value = sorted(CloudApi.JSON.decodeFromString(ListSerializer(Watched.serializer()), text))
        }
    }

    fun saveConfig(url: String, token: String) {
        val c = Config(url.trim().trimEnd('/'), token.trim())
        prefs().edit().putString("url", c.url).putString("token", c.token).apply()
        _config.value = c
        _status.value = null
        _error.value = null
    }

    fun clearError() { _error.value = null }

    private fun api(): CloudApi {
        val c = _config.value
        if (!c.isComplete) throw CloudException("还没有连接云端：请在设置里填写云端地址和口令")
        return CloudApi(c.url, c.token)
    }

    // ───────── 同步 ─────────

    /** 拉取关注列表、邮件待确认和云端状态（只读，不花飞常准额度） */
    suspend fun sync(): Boolean = syncLock.withLock {
        if (!_config.value.isComplete) return false
        _syncing.value = true
        try {
            val api = api()
            val list = api.watched()
            setWatched(list)
            _mail.value = runCatching { api.mail() }.getOrDefault(_mail.value)
            _status.value = runCatching { api.status() }.getOrNull() ?: _status.value
            _lastSync.value = Instant.now()
            _error.value = null
            true
        } catch (e: Exception) {
            _error.value = e.message ?: "同步失败"
            false
        } finally {
            _syncing.value = false
        }
    }

    // ───────── 查询 ─────────

    suspend fun searchByNumber(flightNo: String, date: LocalDate): List<Flight> {
        val list = api().searchByNumber(flightNo.uppercase().replace(" ", ""), date.toString())
        if (list.isEmpty()) throw CloudException("没有找到这个航班")
        return list
    }

    suspend fun searchByRoute(dep: String, arr: String, date: LocalDate): List<Flight> {
        val list = api().searchByRoute(dep.uppercase().trim(), arr.uppercase().trim(), date.toString())
        if (list.isEmpty()) throw CloudException("这天没有找到直飞航班")
        return list
    }

    private val weatherCache = mutableMapOf<String, Pair<LocalDate, List<WeatherDay>>>()

    /** 机场天气：同一机场每天只问一次云端（云端自己也有每日缓存） */
    suspend fun weather(airport: String): List<WeatherDay> {
        val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
        weatherCache[airport]?.let { (d, days) -> if (d == today) return days }
        val days = api().weather(airport)
        weatherCache[airport] = today to days
        return days
    }

    // ───────── 关注 ─────────

    fun isWatched(id: String) = _watched.value.any { it.id == id }

    suspend fun watch(flight: Flight) {
        if (isWatched(flight.key)) return
        setWatched(_watched.value + Watched(flight, listOfNotNull(flight.position)))   // 先在本地显示
        try {
            api().add(flight)
        } catch (e: Exception) {
            _error.value = "关注失败：${e.message}"
        }
        sync()
    }

    suspend fun unwatch(id: String) {
        setWatched(_watched.value.filterNot { it.id == id })
        try {
            api().remove(id)
        } catch (e: Exception) {
            _error.value = "取消关注失败：${e.message}"
            sync()
        }
    }

    /** 立即刷新一个航班（会花一次飞常准查询） */
    suspend fun refresh(id: String) {
        try {
            val w = api().refresh(id)
            setWatched(_watched.value.map { if (it.id == id) w else it })
            _error.value = null
        } catch (e: Exception) {
            _error.value = e.message
        }
    }

    // ───────── 邮件待确认 ─────────

    /** 短信里识别到的航班 → 云端待确认（返回新加入的数量） */
    suspend fun submitFound(items: List<Map<String, String?>>): Int = api().submitMail(items)

    /**
     * 关注 / 忽略一条待确认航班。失败时抛出，由界面显示在这一条下面；
     * 云端已经没有这一条（别处处理过）就直接从列表里拿掉并同步。
     */
    suspend fun resolveMail(m: MailFlight, accept: Boolean) {
        try {
            api().resolveMail(m.id, accept)
        } catch (e: CloudException) {
            if (e.status != 404 || e.message?.contains("待确认列表里没有") != true) throw e
        }
        _mail.update { list -> list.filterNot { it.id == m.id } }
        if (accept) sync() else runCatching { sync() }
    }

    suspend fun testPush() = api().testPush()

    suspend fun latestApp(): AppRelease = api().latestApp()
    suspend fun downloadApp(versionCode: Long, dest: java.io.File, size: Long?, onProgress: (Long, Long) -> Unit) =
        api().downloadApp(versionCode, dest, size, onProgress)

    // ───────── 内部 ─────────

    private suspend fun setWatched(list: List<Watched>) {
        val s = sorted(list)
        _watched.value = s
        runCatching {
            cacheFile().writeText(CloudApi.JSON.encodeToString(ListSerializer(Watched.serializer()), s))
        }
        onDataChanged?.invoke(appContext)
    }

    fun sorted(list: List<Watched>): List<Watched> = list.sortedWith(
        compareBy<Watched> { it.flight.phase.isFinished }.thenBy { it.flight.departure.best ?: Instant.MAX },
    )

    private fun prefs() = appContext.getSharedPreferences("flightdesk", Context.MODE_PRIVATE)
    private fun cacheFile() = File(appContext.filesDir, "watched.json")
}
