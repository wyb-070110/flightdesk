package app.flightdesk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flightdesk.data.AirportRef
import app.flightdesk.data.Flight
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.Phase
import app.flightdesk.data.PreviousFlight
import app.flightdesk.data.Times
import app.flightdesk.data.WeatherDay
import app.flightdesk.data.parseInstant
import app.flightdesk.util.TimeFmt
import app.flightdesk.util.situation
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    id: String,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
) {
    val watchedList by FlightRepo.watched.collectAsStateWithLifecycle()
    val w = watchedList.find { it.id == id }
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var refreshing by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }

    if (w == null) {
        Scaffold(
            containerColor = FlightTheme.pageBackground,
            topBar = {
                TopAppBar(
                    title = { Text("航班详情", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = FlightTheme.pageBackground,
                    ),
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "航班已移除",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        return
    }

    val flight = w.flight

    var originWeather by remember(flight.origin.code) { mutableStateOf<WeatherState>(WeatherState.Loading) }
    var destWeather by remember(flight.destination.code) { mutableStateOf<WeatherState>(WeatherState.Loading) }

    LaunchedEffect(flight.origin.code) {
        originWeather = WeatherState.Loading
        originWeather = try {
            WeatherState.Loaded(FlightRepo.weather(flight.origin.code))
        } catch (e: Exception) {
            WeatherState.Error(e.message ?: "天气加载失败")
        }
    }

    LaunchedEffect(flight.destination.code) {
        destWeather = WeatherState.Loading
        destWeather = try {
            WeatherState.Loaded(FlightRepo.weather(flight.destination.code))
        } catch (e: Exception) {
            WeatherState.Error(e.message ?: "天气加载失败")
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = if (showBackButton) Color.Transparent else FlightTheme.pageBackground.copy(alpha = 0.86f),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = flight.flightNo,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge.merge(TnumStyle),
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    }
                },
                actions = {
                    if (refreshing) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    refreshing = true
                                    actionError = null
                                    try {
                                        FlightRepo.refresh(id)
                                    } catch (e: Exception) {
                                        actionError = e.message ?: "刷新失败"
                                    } finally {
                                        refreshing = false
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新",
                            )
                        }
                    }

                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多",
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "取消关注",
                                        color = scheme.error,
                                        fontWeight = FontWeight.Medium,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    scope.launch {
                                        actionError = null
                                        try {
                                            FlightRepo.unwatch(id)
                                            onBack()
                                        } catch (e: Exception) {
                                            actionError = e.message ?: "取消关注失败"
                                        }
                                    }
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = scheme.surfaceContainer.copy(alpha = 0.92f),
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (actionError != null) {
                item(key = "action_error") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                    ) {
                        Text(
                            text = actionError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            item(key = "header") {
                FlightHeader(flight)
            }

            item(key = "route_card") {
                RouteCard(flight)
            }

            item(key = "situation") {
                val pair = semantic.tone(flight.phase.tone)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = pair.container,
                    contentColor = pair.content,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = flight.situation(),
                            style = MaterialTheme.typography.titleSmall.merge(TnumStyle),
                        )
                    }
                }
            }

            item(key = "info_grid") {
                InfoGrid(flight)
            }

            flight.extra?.let { extra ->
                item(key = "extra") { ExtraSection(flight, extra) }
            }

            item(key = "previous") {
                PreviousFlightCard(flight.previous)
            }

            item(key = "map") {
                FlightMap(
                    flight = flight,
                    track = w.track,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(24.dp)),
                )
            }

            item(key = "weather") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AirportWeatherCard(
                        airport = flight.origin,
                        flightDate = flight.date,
                        label = "出发地天气",
                        state = originWeather,
                    )
                    AirportWeatherCard(
                        airport = flight.destination,
                        flightDate = flight.date,
                        label = "目的地天气",
                        state = destWeather,
                    )
                }
            }

            item(key = "footer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val updatedAt = flight.lastUpdated?.let(::parseInstant)
                    Surface(
                        shape = CircleShape,
                        color = scheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "更新于 ${TimeFmt.relative(updatedAt)}",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                    if (!w.lastError.isNullOrBlank()) {
                        Text(
                            text = w.lastError,
                            color = scheme.error,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlightHeader(flight: Flight) {
    val scheme = MaterialTheme.colorScheme
    val isCancelled = flight.phase == Phase.CANCELLED
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = flight.flightNo,
                color = scheme.onSurface,
                style = MaterialTheme.typography.displaySmall.merge(TnumStyle).copy(
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                ),
            )
            PhaseBadge(flight.phase)
        }

        val meta = listOfNotNull(
            flight.airline?.takeIf { it.isNotBlank() },
            flight.aircraftType?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            AirlineBadge(flight.flightNo, showAllianceName = true, size = 18.dp)
            RouteBadge(flight.routeKind)
            DelayBadge(flight.departure.delayMinutes)
        }
    }
}

@Composable
private fun RouteCard(flight: Flight) {
    val scheme = MaterialTheme.colorScheme
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val depPlannedOrBest = flight.departure.plannedAt ?: flight.departure.best
    val dateStr = if (depPlannedOrBest != null) {
        TimeFmt.dateLabel(depPlannedOrBest, depZone)
    } else {
        runCatching { TimeFmt.dateLabel(LocalDate.parse(flight.date)) }.getOrDefault(flight.date)
    }
    val durationStr = TimeFmt.duration(flight.departure.best, flight.arrival.best)
    val zoneDiffStr = TimeFmt.zoneDiff(flight)
    val progress = flight.progress().toFloat().coerceIn(0f, 1f)
    val activeColor = FlightTheme.semantic.tone(flight.phase.tone).content

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "出发 · $dateStr（当地）",
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge.merge(TnumStyle),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AirportColumn(
                    airport = flight.origin,
                    alignEnd = false,
                    modifier = Modifier.weight(1f),
                )

                Column(
                    modifier = Modifier.weight(1.1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (durationStr != null) {
                        Text(
                            text = durationStr,
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium.merge(TnumStyle),
                        )
                    }
                    FlightProgressTrack(
                        progress = progress,
                        activeColor = activeColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (zoneDiffStr != null) {
                        Text(
                            text = "时差 $zoneDiffStr",
                            color = scheme.outline,
                            style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                        )
                    }
                }

                AirportColumn(
                    airport = flight.destination,
                    alignEnd = true,
                    modifier = Modifier.weight(1f),
                )
            }

            // 内嵌色阶时间区块
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = FlightTheme.innerContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TimesColumn(
                        title = "出发（${flight.origin.code}）",
                        times = flight.departure,
                        zone = depZone,
                        base = null,
                        baseZone = null,
                        modifier = Modifier.weight(1f),
                    )
                    TimesColumn(
                        title = "到达（${flight.destination.code}）",
                        times = flight.arrival,
                        zone = arrZone,
                        base = depPlannedOrBest,
                        baseZone = depZone,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AirportColumn(
    airport: AirportRef,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val alignment = if (alignEnd) Alignment.End else Alignment.Start
    val textAlign = if (alignEnd) TextAlign.End else TextAlign.Start
    Column(
        modifier = modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = airport.code,
            color = scheme.onSurface,
            style = MaterialTheme.typography.headlineMedium.merge(TnumStyle).copy(
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            ),
            textAlign = textAlign,
        )
        Text(
            text = airport.city ?: airport.displayName,
            color = scheme.onSurface,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
        if (!airport.name.isNullOrBlank() && airport.name != airport.city) {
            Text(
                text = airport.name,
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
            )
        }
        if (!airport.terminal.isNullOrBlank()) {
            Text(
                text = "航站楼 ${airport.terminal}",
                color = scheme.primary,
                style = MaterialTheme.typography.labelSmall.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
                textAlign = textAlign,
            )
        }
    }
}

@Composable
private fun TimesColumn(
    title: String,
    times: Times,
    zone: ZoneId,
    base: Instant?,
    baseZone: ZoneId?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val planned = times.plannedAt
    val estimated = times.estimatedAt
    val actual = times.actualAt

    val bestKey = when {
        actual != null -> "actual"
        estimated != null -> "estimated"
        planned != null -> "planned"
        else -> ""
    }
    val delayed = (times.delayMinutes ?: 0) >= 5

    fun fmt(t: Instant?): String = if (base != null && baseZone != null) {
        TimeFmt.hm(t, zone, base, baseZone)
    } else {
        TimeFmt.hm(t, zone)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        )
        TimeRow(
            label = "计划",
            value = fmt(planned),
            isPrimary = bestKey == "planned",
            highlightColor = scheme.onSurface,
        )
        TimeRow(
            label = "预计",
            value = fmt(estimated),
            isPrimary = bestKey == "estimated",
            highlightColor = if (delayed) semantic.warning.content else scheme.onSurface,
        )
        TimeRow(
            label = "实际",
            value = fmt(actual),
            isPrimary = bestKey == "actual",
            highlightColor = if (delayed) semantic.warning.content else semantic.onTime.content,
        )
    }
}

@Composable
private fun TimeRow(
    label: String,
    value: String,
    isPrimary: Boolean,
    highlightColor: Color,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (isPrimary) scheme.onSurface else scheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
        Text(
            text = value,
            color = when {
                value == "--" -> scheme.outline
                isPrimary -> highlightColor
                else -> scheme.onSurfaceVariant
            },
            style = (if (isPrimary) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall)
                .merge(TnumStyle)
                .copy(fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Normal),
        )
    }
}

@Composable
private fun InfoGrid(flight: Flight) {
    val scheme = MaterialTheme.colorScheme
    val items = listOf(
        "值机柜台" to flight.checkInCounters,
        "登机口" to flight.boardingGate,
        "行李转盘" to flight.baggageClaim,
        "出发航站楼" to flight.origin.terminal,
        "到达航站楼" to flight.destination.terminal,
        "机号" to flight.registration,
        "准点率" to flight.onTimeRate,
        "共享航班" to flight.shareCodes.takeIf { it.isNotEmpty() }?.joinToString(", "),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { (label, rawValue) ->
                    val value = rawValue?.takeIf { it.isNotBlank() }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(18.dp),
                        color = FlightTheme.cardContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = label,
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                text = value ?: "待公布",
                                color = if (value != null) scheme.onSurface else scheme.outline,
                                style = MaterialTheme.typography.titleSmall.merge(TnumStyle).copy(
                                    fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PreviousFlightCard(prev: PreviousFlight?) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "前序航班",
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            if (prev == null) {
                Text(
                    text = "暂无前序航班信息",
                    color = scheme.outline,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = prev.flightNo,
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = "${prev.origin.code} → ${prev.destination.code}",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium.merge(TnumStyle),
                        )
                    }
                    PhaseBadge(prev.phase)
                }

                val destZone = prev.destination.zone
                val arrivalLabel = when {
                    prev.arrival.actualAt != null ->
                        "实际到达 ${TimeFmt.hm(prev.arrival.actualAt, destZone)}"
                    prev.arrival.estimatedAt != null ->
                        "预计到达 ${TimeFmt.hm(prev.arrival.estimatedAt, destZone)}"
                    else ->
                        "计划到达 ${TimeFmt.hm(prev.arrival.plannedAt, destZone)}"
                }
                Text(
                    text = arrivalLabel,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall.merge(TnumStyle),
                )
            }
        }
    }
}

private sealed interface WeatherState {
    data object Loading : WeatherState
    data class Loaded(val days: List<WeatherDay>) : WeatherState
    data class Error(val message: String) : WeatherState
}

@Composable
private fun AirportWeatherCard(
    airport: AirportRef,
    flightDate: String,
    label: String,
    state: WeatherState,
) {
    val scheme = MaterialTheme.colorScheme
    val isFallbackToday = state is WeatherState.Loaded &&
        state.days.isNotEmpty() &&
        state.days.none { it.date.startsWith(flightDate) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = label,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = "${airport.code} · ${airport.displayName}",
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isFallbackToday) {
                    Text(
                        text = "距出行较远 · 显示今日天气",
                        color = scheme.outline,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }

            when (state) {
                is WeatherState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "加载天气中…",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                is WeatherState.Error -> {
                    Text(
                        text = state.message,
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                is WeatherState.Loaded -> {
                    if (state.days.isEmpty()) {
                        Text(
                            text = "暂无天气数据",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.days) { day ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = FlightTheme.innerContainer,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .width(108.dp)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = day.date,
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = day.summary,
                                            color = scheme.onSurface,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val tempText = listOfNotNull(
                                            day.tempLow?.takeIf { it.isNotBlank() },
                                            day.tempHigh?.takeIf { it.isNotBlank() },
                                        ).joinToString(" ~ ").ifEmpty { "--" }
                                        Text(
                                            text = tempText,
                                            color = scheme.primary,
                                            style = MaterialTheme.typography.labelMedium.merge(TnumStyle).copy(
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraSection(flight: Flight, e: app.flightdesk.data.FlightExtra) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val dz = flight.origin.zone
    val az = flight.destination.zone
    fun t(iso: String?, zone: java.time.ZoneId): String? =
        iso?.let { app.flightdesk.data.parseInstant(it) }?.let { TimeFmt.hm(it, zone) }
    fun join(vararg v: String?): String? = v.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null }

    val groups = listOf(
        "时间节点" to listOf(
            "值机截止" to t(e.checkInClose, dz),
            "开始登机" to t(e.boardingStart, dz),
            "登机结束" to t(e.boardingEnd, dz),
            "撤轮挡" to t(e.gateOut, dz),
            "上轮挡" to t(e.gateIn, az),
            "预计出站" to t(e.exitTime, az),
        ),
        "机场与登机" to listOf(
            "头等/公务值机" to e.premiumCheckIn,
            "建议入口" to e.entrance,
            "出发机位" to join(e.departureStand, e.departureBridge),
            "到达机位" to join(e.arrivalStand, e.arrivalBridge),
            "经停" to e.stopover,
        ),
        "飞机与航线" to listOf(
            "机型" to e.aircraftName,
            "机龄" to e.aircraftAgeYears?.let { if (it < 1) "不到 1 年" else "${it.toInt()} 年" },
            "距离" to e.distanceKm?.let { "${it.toInt()} 公里" },
            "飞行时长" to e.durationMinutes?.toInt()?.let { if (it >= 60) "${it / 60} 小时 ${it % 60} 分" else "$it 分钟" },
        ),
        "今日天气" to listOf(
            "出发地" to e.departureWeather?.text,
            "目的地" to e.arrivalWeather?.text,
        ),
    )
    val phones = listOf(
        "航司客服" to e.airlinePhone,
        "出发机场" to e.departureAirportPhone,
        "到达机场" to e.arrivalAirportPhone,
    ).filter { !it.second.isNullOrBlank() }
    val context = androidx.compose.ui.platform.LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        e.delayReason?.takeIf { it.isNotBlank() }?.let { reason ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = semantic.warning.container,
                contentColor = semantic.warning.content,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "延误原因：$reason",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        groups.forEach { (title, items) ->
            val shown = items.filter { !it.second.isNullOrBlank() }
            if (shown.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = title,
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    shown.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (label, value) -> ExtraCell(label, value!!, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (phones.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "电话（点一下拨号）",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                phones.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (label, number) ->
                            ExtraCell(
                                label = label,
                                value = number!!,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_DIAL,
                                                    android.net.Uri.parse("tel:$number"),
                                                ),
                                            )
                                        }
                                    },
                                valueColor = scheme.primary,
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraCell(
    label: String,
    value: String,
    modifier: Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = value,
                color = valueColor,
                style = MaterialTheme.typography.titleSmall.merge(TnumStyle),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
