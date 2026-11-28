package app.flightdesk

import android.app.Application
import app.flightdesk.data.FlightRepo
import app.flightdesk.widget.FlightWidget
import app.flightdesk.widget.WidgetRefreshWorker
import org.osmdroid.config.Configuration

class FlightDeskApp : Application() {
    override fun onCreate() {
        super.onCreate()
        app.flightdesk.data.Airports.init(this)
        FlightRepo.init(this)
        // FCM 推送：云端配置好后自动注册设备；没有 google-services.json 时自动跳过
        app.flightdesk.push.PushSetup.start(this)
        // 数据一变就刷新桌面小组件；另有每 15 分钟的后台同步（只读云端）
        FlightRepo.onDataChanged = {
            FlightWidget.refreshAll(it)
            app.flightdesk.push.PinnedFlight.update(it, FlightRepo.watched.value)   // 起飞前 2 小时常驻通知
        }
        WidgetRefreshWorker.schedule(this)
        // osmdroid：瓦片缓存放在 app 私有目录，按 OSM 规定带上 User-Agent
        Configuration.getInstance().apply {
            userAgentValue = "FlightDesk/${BuildConfigCompat.versionName(this@FlightDeskApp)}"
            osmdroidBasePath = filesDir
            osmdroidTileCache = cacheDir.resolve("osm-tiles")
        }
    }
}

object BuildConfigCompat {
    fun versionName(app: Application): String =
        runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "0"
}
