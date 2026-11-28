package app.flightdesk.push

import android.content.Context
import android.os.Build
import android.util.Log
import app.flightdesk.data.FlightRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 把 FCM token 注册到云端 POST /api/devices（Bearer 口令同 FlightRepo.config） */
object DeviceRegistrar {
    private const val TAG = "FlightDeskPush"
    private const val PREFS = "push"
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun register(context: Context, token: String) {
        val c = FlightRepo.config.value
        if (!c.isComplete || token.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fingerprint = "${c.url}|${token}"
        if (prefs.getString("registered", null) == fingerprint) return

        val body = JSONObject()
            .put("token", token)
            .put("platform", "android")
            .put("name", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url("${c.url.trimEnd('/')}/api/devices")
            .header("Authorization", "Bearer ${c.token}")
            .post(body)
            .build()
        withContext(Dispatchers.IO) {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error("云端返回 ${r.code}: ${r.body?.string()?.take(200)}")
            }
        }
        prefs.edit().putString("registered", fingerprint).apply()
        Log.i(TAG, "设备已注册到云端")
    }

    /** token 变了（onNewToken）时清掉记录，下次一定重新注册 */
    fun forget(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("registered").apply()
    }
}
