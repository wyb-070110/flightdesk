package app.flightdesk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.flightdesk.data.FlightRepo
import app.flightdesk.ui.DetailScreen
import app.flightdesk.ui.FlightDeskTheme
import app.flightdesk.ui.HomeScreen
import app.flightdesk.ui.SearchScreen
import app.flightdesk.ui.SettingsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle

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
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onOpenFlight = { nav.navigate("detail/${it}") },
                            onSearch = { nav.navigate("search") },
                            onSettings = { nav.navigate("settings") },
                        )
                    }
                    composable("search") {
                        SearchScreen(
                            onBack = { nav.popBackStack() },
                            onOpenFlight = { id -> nav.navigate("detail/$id") { popUpTo("home") } },
                        )
                    }
                    composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                        DetailScreen(id = entry.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
                    }
                    composable("settings") {
                        SettingsScreen(onBack = { nav.popBackStack() })
                    }
                }
                // 从小组件点进来时直接打开对应航班
                if (startId != null) {
                    androidx.compose.runtime.LaunchedEffect(startId) { nav.navigate("detail/$startId") }
                }
            }
        }
    }

    companion object {
        const val EXTRA_FLIGHT_ID = "flightId"
    }
}
