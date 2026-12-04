package app.flightdesk.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flightdesk.data.Flight
import app.flightdesk.data.FlightRepo
import app.flightdesk.util.TimeFmt
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenFlight: (String) -> Unit,
    isExpanded: Boolean = false,
    showBackButton: Boolean = true,
) {
    val watched by FlightRepo.watched.collectAsStateWithLifecycle()
    val watchedIds = remember(watched) { watched.map { it.id }.toSet() }

    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var mode by remember { mutableIntStateOf(0) } // 0 = 按航班号, 1 = 按航线
    var flightNo by remember { mutableStateOf("") }
    var dep by remember { mutableStateOf("") }
    var arr by remember { mutableStateOf("") }
    var selectedDate by remember { mutableStateOf(today) }
    var showDateDialog by remember { mutableStateOf(false) }

    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Flight>>(emptyList()) }
    var hasSearched by remember { mutableStateOf(false) }
    var watchingKey by remember { mutableStateOf<String?>(null) }

    val canSearch = !loading && if (mode == 0) {
        flightNo.isNotBlank()
    } else {
        dep.trim().length >= 3 && arr.trim().length >= 3
    }

    fun doSearch() {
        if (!canSearch) return
        scope.launch {
            loading = true
            errorMsg = null
            hasSearched = true
            try {
                results = if (mode == 0) {
                    FlightRepo.searchByNumber(flightNo.trim().uppercase(), selectedDate)
                } else {
                    FlightRepo.searchByRoute(dep.trim(), arr.trim(), selectedDate)
                }
            } catch (e: Exception) {
                errorMsg = e.message ?: "查询失败"
                results = emptyList()
            } finally {
                loading = false
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = FlightTheme.innerContainer,
        unfocusedContainerColor = FlightTheme.innerContainer,
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = scheme.outlineVariant.copy(alpha = 0.5f),
    )

    val searchFormCard: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FlightTheme.cardContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val options = listOf("按航班号", "按航线")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = mode == index,
                            onClick = {
                                mode = index
                                errorMsg = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                        ) {
                            Text(
                                text = label,
                                fontWeight = if (mode == index) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = flightNo,
                        onValueChange = { v ->
                            flightNo = v.uppercase().filter { it.isLetterOrDigit() }
                        },
                        label = { Text("航班号") },
                        placeholder = { Text("例 MU5101") },
                        singleLine = true,
                        textStyle = TnumStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = dep,
                            onValueChange = { v ->
                                dep = v.filter { it.isLetter() || it == ' ' }.take(12).let { t -> if (t.all { c -> c.code < 128 }) t.uppercase() else t }
                            },
                            label = { Text("出发") },
                            placeholder = { Text("北京 / PEK") },
                            singleLine = true,
                            textStyle = TnumStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Next,
                            ),
                            colors = fieldColors,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalIconButton(
                            onClick = {
                                val tmp = dep
                                dep = arr
                                arr = tmp
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "交换出发与到达",
                            )
                        }
                        OutlinedTextField(
                            value = arr,
                            onValueChange = { v ->
                                arr = v.filter { it.isLetter() || it == ' ' }.take(12).let { t -> if (t.all { c -> c.code < 128 }) t.uppercase() else t }
                            },
                            label = { Text("到达") },
                            placeholder = { Text("上海 / SHA") },
                            singleLine = true,
                            textStyle = TnumStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Search,
                            ),
                            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                            colors = fieldColors,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // 北京、上海、东京等城市有多个机场：填城市名查全部，填三字码只查这个机场（云端解析）
                    Text(
                        text = "填城市名查该城市所有机场（北京 = 首都 + 大兴），填三字码只查这个机场",
                        color = scheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }

                val yesterday = today.minusDays(1)
                val tomorrow = today.plusDays(1)
                val isOther = selectedDate != yesterday && selectedDate != today && selectedDate != tomorrow

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "出发日期（当地时间）",
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DateChip(
                            title = "昨天",
                            subtitle = TimeFmt.dateLabel(yesterday),
                            selected = selectedDate == yesterday,
                            onClick = { selectedDate = yesterday },
                            modifier = Modifier.weight(1f),
                        )
                        DateChip(
                            title = "今天",
                            subtitle = TimeFmt.dateLabel(today),
                            selected = selectedDate == today,
                            onClick = { selectedDate = today },
                            modifier = Modifier.weight(1f),
                        )
                        DateChip(
                            title = "明天",
                            subtitle = TimeFmt.dateLabel(tomorrow),
                            selected = selectedDate == tomorrow,
                            onClick = { selectedDate = tomorrow },
                            modifier = Modifier.weight(1f),
                        )
                        DateChip(
                            title = if (isOther) relativeDayTitle(today, selectedDate) else "其他",
                            subtitle = if (isOther) TimeFmt.dateLabel(selectedDate) else "选日期",
                            selected = isOther,
                            onClick = { showDateDialog = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Button(
                    onClick = { doSearch() },
                    enabled = canSearch,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = scheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("查询中…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("查询", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (errorMsg != null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer,
                    ) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "查航班",
                        fontWeight = FontWeight.Bold,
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = scheme.surfaceContainer.copy(alpha = 0.92f),
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        if (isExpanded) {
            // 主屏展开态：左表单 + 右结果双栏工作台
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    searchFormCard()
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (!hasSearched) {
                        item(key = "hint") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = FlightTheme.cardContainer,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 56.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = scheme.secondaryContainer,
                                        modifier = Modifier.size(56.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Search,
                                                contentDescription = null,
                                                tint = scheme.onSecondaryContainer,
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = "输入航班号或航线开始查询",
                                        color = scheme.onSurface,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "查询结果会直接展示在这里，点击「关注」即可同步至行程列表",
                                        color = scheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    } else if (!loading && errorMsg == null && results.isEmpty()) {
                        item(key = "no_results") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = FlightTheme.cardContainer,
                            ) {
                                Text(
                                    text = "没有找到符合条件的航班",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 40.dp),
                                )
                            }
                        }
                    } else if (results.isNotEmpty()) {
                        item(key = "results_header") {
                            Text(
                                text = "查询结果（${results.size}）",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge.merge(TnumStyle),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        items(results, key = { it.key }) { flight ->
                            val alreadyWatched = flight.key in watchedIds || FlightRepo.isWatched(flight.key)
                            SearchResultCard(
                                flight = flight,
                                isWatched = alreadyWatched,
                                busy = watchingKey == flight.key,
                                onWatchOrOpen = {
                                    if (alreadyWatched) {
                                        onOpenFlight(flight.key)
                                    } else {
                                        scope.launch {
                                            watchingKey = flight.key
                                            errorMsg = null
                                            try {
                                                FlightRepo.watch(flight)
                                                onOpenFlight(flight.key)
                                            } catch (e: Exception) {
                                                errorMsg = e.message ?: "关注失败"
                                            } finally {
                                                watchingKey = null
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        } else {
            // 副屏折叠态：单栏竖向流
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "search_panel") { searchFormCard() }

                if (hasSearched && !loading && errorMsg == null && results.isEmpty()) {
                    item(key = "no_results") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = FlightTheme.cardContainer,
                        ) {
                            Text(
                                text = "没有找到符合条件的航班",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                            )
                        }
                    }
                } else if (results.isNotEmpty()) {
                    item(key = "results_header") {
                        Text(
                            text = "查询结果（${results.size}）",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelLarge.merge(TnumStyle),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                    items(results, key = { it.key }) { flight ->
                        val alreadyWatched = flight.key in watchedIds || FlightRepo.isWatched(flight.key)
                        SearchResultCard(
                            flight = flight,
                            isWatched = alreadyWatched,
                            busy = watchingKey == flight.key,
                            onWatchOrOpen = {
                                if (alreadyWatched) {
                                    onOpenFlight(flight.key)
                                } else {
                                    scope.launch {
                                        watchingKey = flight.key
                                        errorMsg = null
                                        try {
                                            FlightRepo.watch(flight)
                                            onOpenFlight(flight.key)
                                        } catch (e: Exception) {
                                            errorMsg = e.message ?: "关注失败"
                                        } finally {
                                            watchingKey = null
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showDateDialog) {
        FlightDatePickerDialog(
            initialDate = selectedDate,
            today = today,
            onDismiss = { showDateDialog = false },
            onConfirm = { picked ->
                selectedDate = picked
                showDateDialog = false
            },
        )
    }
}

private fun relativeDayTitle(today: LocalDate, target: LocalDate): String {
    val diff = ChronoUnit.DAYS.between(today, target)
    return when {
        diff == 2L -> "后天"
        diff > 2L -> "$diff 天后"
        diff < -1L -> "${-diff} 天前"
        else -> TimeFmt.dateLabel(target)
    }
}

@Composable
private fun DateChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) scheme.primaryContainer else FlightTheme.innerContainer,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.merge(TnumStyle).copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (selected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlightDatePickerDialog(
    initialDate: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val pickerState = remember(initialMillis) {
        DatePickerState(locale = java.util.Locale.SIMPLIFIED_CHINESE, initialSelectedDateMillis = initialMillis)
    }
    var text by remember { mutableStateOf("") }
    var textError by remember { mutableStateOf(false) }
    var lastTextMillis by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(pickerState.selectedDateMillis) {
        val current = pickerState.selectedDateMillis
        if (current != null && current != lastTextMillis && text.isNotEmpty()) {
            text = ""
            textError = false
        }
    }

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    if (text.isNotBlank()) {
                        val parsed = DateInput.parse(text, today)
                        if (parsed != null) {
                            onConfirm(parsed)
                        } else {
                            textError = true
                        }
                    } else {
                        val ms = pickerState.selectedDateMillis
                        val picked = if (ms != null) {
                            Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        } else {
                            initialDate
                        }
                        onConfirm(picked)
                    }
                },
            ) {
                Text("确定", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { input ->
                        text = input
                        if (input.isBlank()) {
                            textError = false
                        } else {
                            val parsed = DateInput.parse(input, today)
                            if (parsed != null) {
                                textError = false
                                val ms = parsed.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                lastTextMillis = ms
                                pickerState.selectedDateMillis = ms
                                pickerState.displayedMonthMillis = ms
                            } else {
                                textError = true
                            }
                        }
                    },
                    label = { Text("直接输入日期") },
                    placeholder = { Text("如 20261205、2026-12-05、1205") },
                    singleLine = true,
                    isError = textError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    textStyle = TnumStyle.copy(fontSize = 14.sp),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (textError) {
                    Text(
                        text = "格式：yyyymmdd",
                        color = scheme.error,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            DatePicker(
                state = pickerState,
                title = null,
                showModeToggle = false,
            )
        }
    }
}

@Composable
private fun SearchResultCard(
    flight: Flight,
    isWatched: Boolean,
    busy: Boolean,
    onWatchOrOpen: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val base = flight.departure.best ?: flight.departure.plannedAt
    val depHm = TimeFmt.hm(flight.departure.best, depZone)
    val arrHm = TimeFmt.hm(flight.arrival.best, arrZone, base, depZone)

    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = isWatched, interactionSource = interaction, indication = null, onClick = onWatchOrOpen),
        shape = RoundedCornerShape(20.dp),
        color = FlightTheme.cardContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = flight.flightNo,
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                    )
                    shortAirline(flight.airline)?.let { airline ->
                        Text(
                            text = airline,
                            color = FlightTheme.muted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    AirlineBadge(flight.flightNo)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${flight.origin.code} $depHm",
                        color = scheme.onSurface,
                        style = TicketDigits.copy(fontSize = 18.sp),
                    )
                    Text(
                        text = "→",
                        color = FlightTheme.muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "${flight.destination.code} $arrHm",
                        color = scheme.onSurface,
                        style = TicketDigits.copy(fontSize = 18.sp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PhaseBadge(flight.phase)
                    DelayBadge(flight.departure.delayMinutes)
                }
            }

            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else if (isWatched) {
                FilledTonalButton(
                    onClick = onWatchOrOpen,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "已关注",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            } else {
                Button(
                    onClick = onWatchOrOpen,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "关注",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
