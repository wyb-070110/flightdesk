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

        val startId = intent?.getStringExtra(EXTRA_FLIGHT_ID)
        setContent {
            FlightDeskTheme {
                FlightDeskAdaptiveShell(startFlightId = startId)
            }
        }
    }

    companion object {
        const val EXTRA_FLIGHT_ID = "flightId"
    }
}
