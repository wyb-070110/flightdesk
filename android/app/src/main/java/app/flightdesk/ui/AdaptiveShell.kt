package app.flightdesk.ui

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.flightdesk.data.FlightRepo

private enum class MainTab(val label: String) {
    FLIGHTS("航班"),
    SEARCH("查航班"),
    SETTINGS("设置"),
}

/**
 * Z Fold 8 折叠屏自适应外壳：
 * - 副屏 / 折叠态 (< 600dp)：单栏紧凑导航栈，单手操作优先。
 * - 主屏 / 展开态 (>= 600dp)：左侧 NavigationRail + 双栏 List-Detail / 双栏查航班 / 双栏设置。
 * 折叠与展开切换时共享 selectedFlightId 与 activeTab，保持连续体验。
 */
@Composable
fun FlightDeskAdaptiveShell(startFlightId: String? = null) {
    val watched by FlightRepo.watched.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(MainTab.FLIGHTS) }
    var selectedFlightId by rememberSaveable { mutableStateOf(startFlightId) }

    // 展开态若当前未选中航班（或选中航班已取消关注），默认展示第一班
    LaunchedEffect(watched) {
        if (selectedFlightId != null && watched.none { it.id == selectedFlightId }) {
            selectedFlightId = watched.firstOrNull()?.id
        } else if (selectedFlightId == null && watched.isNotEmpty()) {
            selectedFlightId = watched.first().id
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        FlightAtmosphericBackdrop(modifier = Modifier.fillMaxSize())
        val isExpanded = maxWidth >= 600.dp

        if (!isExpanded) {
            // ───────── 副屏 / 折叠态：单栏导航栈 ─────────
            val nav = rememberNavController()
            NavHost(
                navController = nav,
                startDestination = "home",
                // 进入页面从右侧轻推入并淡入，返回时反向；比默认的慢速淡入淡出更利落
                enterTransition = {
                    androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { it / 5 } +
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220))
                },
                exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)) },
                popEnterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) },
                popExitTransition = {
                    androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(240)) { it / 5 } +
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))
                },
            ) {
                composable("home") {
                    HomeScreen(
                        onOpenFlight = { id ->
                            selectedFlightId = id
                            nav.navigate("detail/$id")
                        },
                        onSearch = {
                            activeTab = MainTab.SEARCH
                            nav.navigate("search")
                        },
                        onSettings = {
                            activeTab = MainTab.SETTINGS
                            nav.navigate("settings")
                        },
                    )
                }
                composable("search") {
                    SearchScreen(
                        onBack = {
                            activeTab = MainTab.FLIGHTS
                            nav.popBackStack()
                        },
                        onOpenFlight = { id ->
                            selectedFlightId = id
                            activeTab = MainTab.FLIGHTS
                            nav.navigate("detail/$id") { popUpTo("home") }
                        },
                        isExpanded = false,
                        showBackButton = true,
                    )
                }
                composable(
                    route = "detail/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    DetailScreen(
                        id = id,
                        onBack = { nav.popBackStack() },
                        showBackButton = true,
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        onBack = {
                            activeTab = MainTab.FLIGHTS
                            nav.popBackStack()
                        },
                        isExpanded = false,
                        showBackButton = true,
                    )
                }
            }
            if (startFlightId != null) {
                LaunchedEffect(startFlightId) {
                    nav.navigate("detail/$startFlightId")
                }
            }
        } else {
            // ───────── 主屏 / 展开态：NavigationRail + 双栏自适应布局 ─────────
            val scheme = MaterialTheme.colorScheme
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    header = {
                        Spacer(Modifier.height(8.dp))
                        FloatingActionButton(
                            onClick = { activeTab = MainTab.SEARCH },
                            shape = RoundedCornerShape(18.dp),
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "查航班",
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    },
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding(),
                ) {
                    NavigationRailItem(
                        selected = activeTab == MainTab.FLIGHTS,
                        onClick = { activeTab = MainTab.FLIGHTS },
                        icon = { Icon(Icons.Rounded.Flight, contentDescription = MainTab.FLIGHTS.label) },
                        label = { Text(MainTab.FLIGHTS.label) },
                    )
                    NavigationRailItem(
                        selected = activeTab == MainTab.SEARCH,
                        onClick = { activeTab = MainTab.SEARCH },
                        icon = { Icon(Icons.Rounded.Search, contentDescription = MainTab.SEARCH.label) },
                        label = { Text(MainTab.SEARCH.label) },
                    )
                    NavigationRailItem(
                        selected = activeTab == MainTab.SETTINGS,
                        onClick = { activeTab = MainTab.SETTINGS },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = MainTab.SETTINGS.label) },
                        label = { Text(MainTab.SETTINGS.label) },
                    )
                }

                // 主工作区
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (activeTab) {
                        MainTab.FLIGHTS -> {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                // 左栏：关注列表
                                Box(
                                    modifier = Modifier
                                        .weight(0.44f)
                                        .fillMaxHeight(),
                                ) {
                                    HomeScreen(
                                        onOpenFlight = { id -> selectedFlightId = id },
                                        onSearch = { activeTab = MainTab.SEARCH },
                                        onSettings = { activeTab = MainTab.SETTINGS },
                                        selectedFlightId = selectedFlightId,
                                        showTopSettings = false,
                                        showFab = false,
                                    )
                                }

                                // 右栏：实时航班详情面板（圆角独立面板，避开状态栏与手势条）
                                Box(
                                    modifier = Modifier
                                        .weight(0.56f)
                                        .fillMaxHeight()
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .padding(top = 8.dp, end = 16.dp, bottom = 12.dp)
                                        .clip(RoundedCornerShape(28.dp)),
                                ) {
                                    val detailId = selectedFlightId?.takeIf { id -> watched.any { it.id == id } }
                                    if (detailId != null) {
                                        // 换航班时右栏轻微上移淡入
                                        androidx.compose.animation.AnimatedContent(
                                            targetState = detailId,
                                            transitionSpec = {
                                                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)) +
                                                    androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(280)) { it / 14 }) togetherWith
                                                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))
                                            },
                                            label = "detailPane",
                                        ) { id ->
                                            DetailScreen(
                                                id = id,
                                                onBack = { selectedFlightId = null },
                                                showBackButton = false,
                                            )
                                        }
                                    } else {
                                        DetailEmptyPane(
                                            hasFlights = watched.isNotEmpty(),
                                            onSearch = { activeTab = MainTab.SEARCH },
                                        )
                                    }
                                }
                            }
                        }

                        MainTab.SEARCH -> {
                            SearchScreen(
                                onBack = { activeTab = MainTab.FLIGHTS },
                                onOpenFlight = { id ->
                                    selectedFlightId = id
                                    activeTab = MainTab.FLIGHTS
                                },
                                isExpanded = true,
                                showBackButton = false,
                            )
                        }

                        MainTab.SETTINGS -> {
                            SettingsScreen(
                                onBack = { activeTab = MainTab.FLIGHTS },
                                isExpanded = true,
                                showBackButton = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailEmptyPane(
    hasFlights: Boolean,
    onSearch: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(28.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.secondaryContainer,
                modifier = Modifier.size(72.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.FlightTakeoff,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = if (hasFlights) "选择左侧航班查看详情" else "暂无行程详情",
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (hasFlights) {
                    "点击左侧任意航班卡片，在这里查看航线地图、登机口、前序航班与机场天气"
                } else {
                    "添加关注航班后，主屏右侧将实时呈现航线轨迹、登机口与天气动态"
                },
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(320.dp),
            )
            if (!hasFlights) {
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onSearch,
                    shape = CircleShape,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("去查航班")
                }
            }
        }
    }
}
