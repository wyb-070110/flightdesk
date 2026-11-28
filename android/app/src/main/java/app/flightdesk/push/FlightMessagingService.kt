package app.flightdesk.push

import android.util.Log
import app.flightdesk.data.FlightRepo
import app.flightdesk.widget.FlightWidget
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 接收云端 FCM 推送（高优先级纯 data 消息，字段：title / body / type / flightId / mailId）。
 * 收到后：① 弹通知（Google 要求高优先级消息必须带来可见通知）② 从云端同步 ③ 刷新桌面小组件。
 */
class FlightMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        DeviceRegistrar.forget(this)
        FlightRepo.init(applicationContext)
        runBlocking {
            withTimeoutOrNull(15_000) {
                runCatching { DeviceRegistrar.register(applicationContext, token) }
                    .onFailure { Log.w(TAG, "新 token 注册失败，下次打开 app 会重试", it) }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val d = message.data
        val title = d["title"] ?: message.notification?.title ?: "FlightDesk"
        val body = d["body"] ?: message.notification?.body ?: ""
        val type = d["type"].orEmpty()

        // 先弹通知，再做网络同步：同步失败也不影响用户看到变化
        // "pin"：云端在起飞前 2 小时发的信号，只用来显示常驻通知，不另弹一条
        if (type != "pin") Notifications.show(applicationContext, title, body, d["flightId"], mail = type == "mail")

        // onMessageReceived 跑在后台线程，高优先级消息大约有 20 秒处理时间
        FlightRepo.init(applicationContext)
        runBlocking {
            withTimeoutOrNull(15_000) {
                runCatching { FlightRepo.sync() }.onFailure { Log.w(TAG, "同步失败", it) }
                runCatching { FlightWidget.refreshAll(applicationContext) }.onFailure { Log.w(TAG, "刷新小组件失败", it) }
                PinnedFlight.update(applicationContext, FlightRepo.watched.value)
            }
        }
    }

    private companion object { const val TAG = "FlightDeskPush" }
}
