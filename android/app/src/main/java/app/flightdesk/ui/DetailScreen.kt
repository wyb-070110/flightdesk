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
import androidx.compose.material3.HorizontalDivider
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
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // 顶栏标题只在大登机牌滚出去后才出现，避免航班号重复两遍
    val showTitle by remember {
        androidx.compose.runtime.derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 180
        }
    }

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
        containerColor = if (showBackButton) Color.Transparent else FlightTheme.pageBackground,
        topBar = {
            TopAppBar(
                title = {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showTitle,
                        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
                    ) {
                        Text(
                            text = "${flight.flightNo}  ${flight.origin.code} → ${flight.destination.code}",
                            style = TicketDigits.copy(fontSize = 20.sp),
                        )
                    }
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
                    scrolledContainerColor = FlightTheme.pageBackground,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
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

            item(key = "ticket") { DetailTicket(flight) }

            item(key = "map") {
                FlightMap(
                    flight = flight,
                    track = w.track,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(22.dp)),
                )
            }

            flight.extra?.delayReason?.takeIf { it.isNotBlank() }?.let { reason ->
                item(key = "delay") {
                    Sheet(title = "延误原因") {
                        Text(
                            reason,
                            color = FlightTheme.semantic.warning.content,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }

            item(key = "info") { InfoSheet(flight) }

            flight.extra?.let { extra ->
                item(key = "phones") { PhoneSheet(extra) }
            }

            flight.previous?.let { prev ->
                item(key = "previous") { PreviousFlightSheet(prev) }
            }

            item(key = "weather") {
                Sheet(title = "天气") {
                    AirportWeather(flight.origin, flight.date, originWeather)
                    HorizontalDivider(thickness = 0.8.dp, color = FlightTheme.hairline, modifier = Modifier.padding(vertical = 12.dp))
                    AirportWeather(flight.destination, flight.date, destWeather)
                }
            }

            item(key = "footer") {
                val updatedAt = flight.lastUpdated?.let(::parseInstant)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "更新于 ${TimeFmt.relative(updatedAt)}",
                        color = FlightTheme.muted,
                        style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                    )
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

/** 详情页顶部的大登机牌：航司、航班号、状态、航线、时刻表，票根是日期/值机/登机口/倒计时 */
@Composable
private fun DetailTicket(flight: Flight) {
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val isCancelled = flight.phase == Phase.CANCELLED
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val depBase = flight.departure.plannedAt ?: flight.departure.best
    val (statusLabel, statusValue) = stubStatus(flight)

    Ticket(
        corner = 26.dp,
        bodyPadding = 20.dp,
        body = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AirlineBadge(flight.flightNo, size = 18.dp)
                val meta = listOfNotNull(shortAirline(flight.airline), flight.aircraftType?.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        color = FlightTheme.muted,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.weight(1f))
                RouteBadge(flight.routeKind)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = flight.flightNo,
                    color = scheme.onSurface,
                    style = TicketDigits.copy(
                        fontSize = 34.sp,
                        lineHeight = 38.sp,
                        textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    modifier = Modifier.weight(1f),
                )
                PhaseBadge(flight.phase)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedText(
                    text = flight.situation(),
                    style = MaterialTheme.typography.bodyMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Medium),
                    color = semantic.tone(flight.phase.tone).content,
                )
                DelayBadge(flight.departure.delayMinutes)
            }
            Spacer(Modifier.height(18.dp))
            TicketRoute(flight, codeSize = 40, showAirlineRow = false)
            TimeFmt.zoneDiff(flight)?.let {
                Text(
                    text = "时差 $it",
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            HorizontalDivider(thickness = 0.8.dp, color = FlightTheme.hairline, modifier = Modifier.padding(top = 14.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                TimesColumn(
                    title = "出发 ${flight.origin.code}",
                    times = flight.departure,
                    zone = depZone,
                    base = null,
                    baseZone = null,
                    modifier = Modifier.weight(1f),
                )
                TimesColumn(
                    title = "到达 ${flight.destination.code}",
                    times = flight.arrival,
                    zone = arrZone,
                    base = depBase,
                    baseZone = depZone,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        stub = {
            StubCell("日期", flightDateLabel(flight), Modifier.weight(1.2f))
            StubCell("值机", flight.checkInCounters?.takeIf { it.isNotBlank() } ?: "—", Modifier.weight(0.9f))
            StubCell("登机口", flight.boardingGate?.takeIf { it.isNotBlank() } ?: "—", Modifier.weight(0.9f))
            StubCell(statusLabel, statusValue, Modifier.weight(1.1f), alignEnd = true)
        },
    )
}

/** 航班信息：只列已知的，未公布的合成一行灰字 */
@Composable
private fun InfoSheet(flight: Flight) {
    val known = listOf(
        "出发航站楼" to flight.origin.terminal,
        "到达航站楼" to flight.destination.terminal,
        "行李转盘" to flight.baggageClaim,
        "机号" to flight.registration,
        "准点率" to flight.onTimeRate,
        "共享航班" to flight.shareCodes.takeIf { it.isNotEmpty() }?.joinToString(", "),
    )
    val shown = known.filter { !it.second.isNullOrBlank() }
    val pending = listOf(
        "值机柜台" to flight.checkInCounters,
        "登机口" to flight.boardingGate,
        "行李转盘" to flight.baggageClaim,
        "机号" to flight.registration,
    ).filter { it.second.isNullOrBlank() }.map { it.first }

    Sheet(title = "航班信息") {
        shown.forEachIndexed { i, (label, value) ->
            DefinitionRow(label, value!!, divider = i > 0)
        }
        if (pending.isNotEmpty()) {
            if (shown.isNotEmpty()) HorizontalDivider(thickness = 0.8.dp, color = FlightTheme.hairline)
            Text(
                text = "待公布：${pending.joinToString("、")}",
                color = FlightTheme.muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
            )
        }
        flight.extra?.let { e -> extraGroups(flight, e) }.orEmpty().forEach { (title, rows) ->
            Text(
                text = title,
                color = FlightTheme.muted,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(top = 18.dp, bottom = 2.dp),
            )
            rows.forEachIndexed { i, (label, value) -> DefinitionRow(label, value, divider = i > 0) }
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
            color = FlightTheme.muted,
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
private fun PreviousFlightSheet(prev: PreviousFlight) {
    val scheme = MaterialTheme.colorScheme
    val destZone = prev.destination.zone
    val arrivalLabel = when {
        prev.arrival.actualAt != null -> "实际到达 ${TimeFmt.hm(prev.arrival.actualAt, destZone)}"
        prev.arrival.estimatedAt != null -> "预计到达 ${TimeFmt.hm(prev.arrival.estimatedAt, destZone)}"
        else -> "计划到达 ${TimeFmt.hm(prev.arrival.plannedAt, destZone)}"
    }
    Sheet(title = "前序航班") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = prev.flightNo,
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
            )
            Text(
                text = "${prev.origin.code} → ${prev.destination.code}",
                color = FlightTheme.muted,
                style = TicketDigits.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
            )
            Spacer(Modifier.weight(1f))
            PhaseBadge(prev.phase)
        }
        Text(
            text = arrivalLabel,
            color = FlightTheme.muted,
            style = MaterialTheme.typography.bodySmall.merge(TnumStyle),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private sealed interface WeatherState {
    data object Loading : WeatherState
    data class Loaded(val days: List<WeatherDay>) : WeatherState
    data class Error(val message: String) : WeatherState
}

@Composable
private fun AirportWeather(
    airport: AirportRef,
    flightDate: String,
    state: WeatherState,
) {
    val scheme = MaterialTheme.colorScheme
    val isFallbackToday = state is WeatherState.Loaded &&
        state.days.isNotEmpty() &&
        state.days.none { it.date.startsWith(flightDate) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = airport.code,
                color = scheme.onSurface,
                style = TicketDigits.copy(fontSize = 18.sp),
            )
            Text(
                text = airport.displayName,
                color = FlightTheme.muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isFallbackToday) {
                Text(
                    text = "离出行还远，先看近几天",
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }

        when (state) {
            is WeatherState.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("加载天气中…", color = FlightTheme.muted, style = MaterialTheme.typography.bodySmall)
            }

            is WeatherState.Error -> Text(state.message, color = FlightTheme.muted, style = MaterialTheme.typography.bodySmall)

            is WeatherState.Loaded -> if (state.days.isEmpty()) {
                Text("暂无天气数据", color = FlightTheme.muted, style = MaterialTheme.typography.bodySmall)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(state.days) { day ->
                        val isFlightDay = day.date.startsWith(flightDate)
                        Column(
                            modifier = Modifier.width(80.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = day.date.takeLast(5).replace('-', '/'),
                                color = if (isFlightDay) scheme.primary else FlightTheme.muted,
                                style = MaterialTheme.typography.labelSmall.merge(TnumStyle).copy(
                                    fontWeight = if (isFlightDay) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                            Text(
                                text = day.summary,
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 2,
                                minLines = 2,
                            )
                            val tempText = listOfNotNull(
                                day.tempLow?.takeIf { it.isNotBlank() },
                                day.tempHigh?.takeIf { it.isNotBlank() },
                            ).joinToString(" ~ ").ifEmpty { "--" }
                            Text(
                                text = tempText,
                                color = FlightTheme.muted,
                                style = MaterialTheme.typography.labelMedium.merge(TnumStyle),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 飞常准的扩展字段按组整理，只留有值的；和票面重复的（飞行时长、当日天气）不再列 */
private fun extraGroups(flight: Flight, e: app.flightdesk.data.FlightExtra): List<Pair<String, List<Pair<String, String>>>> {
    val dz = flight.origin.zone
    val az = flight.destination.zone
    fun t(iso: String?, zone: java.time.ZoneId): String? =
        iso?.let { app.flightdesk.data.parseInstant(it) }?.let { TimeFmt.hm(it, zone) }
    fun join(vararg v: String?): String? = v.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { null }
    return listOf(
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
            "机型" to e.aircraftName?.takeIf { it != flight.aircraftType },
            "机龄" to e.aircraftAgeYears?.let { if (it < 1) "不到 1 年" else "${it.toInt()} 年" },
            "距离" to e.distanceKm?.let { "${it.toInt()} 公里" },
        ),
    ).map { (title, rows) -> title to rows.mapNotNull { (k, v) -> v?.takeIf { it.isNotBlank() }?.let { k to it } } }
        .filter { it.second.isNotEmpty() }
}

@Composable
private fun PhoneSheet(e: app.flightdesk.data.FlightExtra) {
    val phones = listOf(
        "航司客服" to e.airlinePhone,
        "出发机场" to e.departureAirportPhone,
        "到达机场" to e.arrivalAirportPhone,
    ).filter { !it.second.isNullOrBlank() }
    if (phones.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current
    Sheet(title = "电话 · 点一下拨号") {
        phones.forEachIndexed { i, (label, number) ->
            DefinitionRow(
                label = label,
                value = number!!,
                divider = i > 0,
                valueColor = MaterialTheme.colorScheme.primary,
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:$number")),
                        )
                    }
                },
            )
        }
    }
}
