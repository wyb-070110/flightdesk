package app.flightdesk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.flightdesk.data.FlightRepo
import app.flightdesk.ui.FlightDeskAdaptiveShell
import app.flightdesk.ui.FlightDeskTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Android 13+ 要运行时申请通知权限，否则 FCM 推来的航班变化弹不出来
        if (app.flightdesk.push.PushSetup.needsNotificationPermission(this)) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
                .launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        // 前台时每分钟同步一次云端（只读，不花飞常准额度）；后台不跑，推送交给 ntfy
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    FlightRepo.sync()
                    delay(60_000)
                }
            }
        }

        handleUpdateIntent(intent)
        // 打开 app 时也顺便查一次新版（每 6 小时最多一次）
        lifecycleScope.launch { runCatching { app.flightdesk.update.AppUpdate.checkInBackground(applicationContext) } }

        val startId = intent?.getStringExtra(EXTRA_FLIGHT_ID)
        setContent {
            FlightDeskTheme {
                FlightDeskAdaptiveShell(startFlightId = startId)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleUpdateIntent(intent)
    }

    /** 点了"有新版本"通知：直接下载并安装 */
    private fun handleUpdateIntent(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(EXTRA_UPDATE, false) != true) return
        intent.removeExtra(EXTRA_UPDATE)
        val up = app.flightdesk.update.AppUpdate
        if (!up.ensureInstallAllowed(this)) {
            android.widget.Toast.makeText(this, "请先允许 FlightDesk「安装未知应用」，再点一次更新通知或去设置里更新", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            try {
                val rel = up.check(this@MainActivity)
                if (rel == null) {
                    android.widget.Toast.makeText(this@MainActivity, "已经是最新版", android.widget.Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (up.downloaded(this@MainActivity, rel) == null) {
                    android.widget.Toast.makeText(this@MainActivity, "正在下载 ${rel.versionName}…", android.widget.Toast.LENGTH_SHORT).show()
                }
                up.downloadAndInstall(this@MainActivity, rel)
            } catch (e: Exception) {
                android.widget.Toast.makeText(this@MainActivity, e.message ?: "更新失败", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val EXTRA_FLIGHT_ID = "flightId"
        const val EXTRA_UPDATE = "openUpdate"
    }
}
