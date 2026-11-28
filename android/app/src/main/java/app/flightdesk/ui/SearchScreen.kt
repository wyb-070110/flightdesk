package app.flightdesk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
) {
    // 观察 watched 以便 watch() 之后列表里的“已关注”状态即时刷新
    val watched by FlightRepo.watched.collectAsStateWithLifecycle()
    val watchedIds = remember(watched) { watched.map { it.id }.toSet() }

    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }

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
                    FlightRepo.searchByRoute(dep.trim().uppercase(), arr.trim().uppercase(), selectedDate)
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
        focusedBorderColor = FD.Accent,
        unfocusedBorderColor = FD.Line,
        focusedTextColor = FD.TextPrimary,
        unfocusedTextColor = FD.TextPrimary,
        focusedContainerColor = FD.Surface,
        unfocusedContainerColor = FD.Surface,
        cursorColor = FD.Accent,
        focusedLabelColor = FD.Accent,
        unfocusedLabelColor = FD.TextSecondary,
        focusedPlaceholderColor = FD.TextTertiary,
        unfocusedPlaceholderColor = FD.TextTertiary,
    )

    Scaffold(
        containerColor = FD.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "查航班",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FD.Background,
                    titleContentColor = FD.TextPrimary,
                    navigationIconContentColor = FD.TextPrimary,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 模式切换：按航班号 / 按航线
            item(key = "mode_selector") {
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
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = FD.Accent.copy(alpha = 0.22f),
                                activeContentColor = FD.Accent,
                                activeBorderColor = FD.Accent,
                                inactiveContainerColor = FD.Surface,
                                inactiveContentColor = FD.TextSecondary,
                                inactiveBorderColor = FD.Line,
                            ),
                        ) {
                            Text(
                                text = label,
                                fontWeight = if (mode == index) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            // 输入框
            item(key = "inputs") {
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
                        shape = RoundedCornerShape(12.dp),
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
                                dep = v.uppercase().filter { it.isLetter() }.take(3)
                            },
                            label = { Text("出发") },
                            placeholder = { Text("如 PEK") },
                            singleLine = true,
                            textStyle = TnumStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Next,
                            ),
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                val tmp = dep
                                dep = arr
                                arr = tmp
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = "交换出发与到达",
                                tint = FD.Accent,
                            )
                        }
                        OutlinedTextField(
                            value = arr,
                            onValueChange = { v ->
                                arr = v.uppercase().filter { it.isLetter() }.take(3)
                            },
                            label = { Text("到达") },
                            placeholder = { Text("如 SHA") },
                            singleLine = true,
                            textStyle = TnumStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Search,
                            ),
                            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 出发日期（当地时间）
            item(key = "date_selector") {
                val yesterday = today.minusDays(1)
                val tomorrow = today.plusDays(1)
                val isOther = selectedDate != yesterday && selectedDate != today && selectedDate != tomorrow

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "出发日期（当地时间）",
                        color = FD.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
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
                            title = if (isOther) relativeDayTitle(today, selectedDate) else "其他日期",
                            subtitle = if (isOther) TimeFmt.dateLabel(selectedDate) else "选择",
                            selected = isOther,
                            onClick = { showDateDialog = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 查询按钮 & 错误提示
            item(key = "search_action") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { doSearch() },
                        enabled = canSearch,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FD.Accent,
                            contentColor = Color.White,
                            disabledContainerColor = FD.SurfaceHigh,
                            disabledContentColor = FD.TextTertiary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("查询中…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("查询", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            color = FD.Red,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            // 查询结果
            if (hasSearched && !loading && errorMsg == null && results.isEmpty()) {
                item(key = "no_results") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = FD.Surface,
                        border = BorderStroke(1.dp, FD.Line),
                    ) {
                        Text(
                            text = "没有找到符合条件的航班",
                            color = FD.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                        )
                    }
                }
            } else if (results.isNotEmpty()) {
                item(key = "results_header") {
                    Text(
                        text = "查询结果（${results.size}）",
                        color = FD.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = TnumStyle,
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
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) FD.Accent.copy(alpha = 0.16f) else FD.Surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) FD.Accent else FD.Line,
        ),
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
                color = if (selected) FD.Accent else FD.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = TnumStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (selected) FD.TextPrimary else FD.TextSecondary,
                fontSize = 11.sp,
                style = TnumStyle,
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
    val initialMillis = remember(initialDate) {
        initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    var text by remember { mutableStateOf("") }
    var textError by remember { mutableStateOf(false) }
    var lastTextMillis by remember { mutableStateOf<Long?>(null) }

    // 如果用户在日历里直接点选了日期，清空手动输入错误并同步
    LaunchedEffect(pickerState.selectedDateMillis) {
        val current = pickerState.selectedDateMillis
        if (current != null && current != lastTextMillis && text.isNotEmpty()) {
            text = ""
            textError = false
        }
    }

    // 日历一律用中文（不跟随系统语言），与 Mac 版一致
    val baseConfig = LocalConfiguration.current
    val zhConfig = remember(baseConfig) {
        android.content.res.Configuration(baseConfig).apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
    }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = DatePickerDefaults.colors(containerColor = FD.Surface),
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
                Text("确定", color = FD.Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = FD.TextSecondary)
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FD.Accent,
                        unfocusedBorderColor = FD.Line,
                        errorBorderColor = FD.Red,
                        focusedTextColor = FD.TextPrimary,
                        unfocusedTextColor = FD.TextPrimary,
                        focusedContainerColor = FD.Background,
                        unfocusedContainerColor = FD.Background,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (textError) {
                    Text(
                        text = "格式：yyyymmdd",
                        color = FD.Red,
                        fontSize = 12.sp,
                    )
                }
            }

            CompositionLocalProvider(LocalConfiguration provides zhConfig) {
            DatePicker(
                state = pickerState,
                title = null,
                showModeToggle = false,
                colors = DatePickerDefaults.colors(
                    containerColor = FD.Surface,
                    headlineContentColor = FD.TextPrimary,
                    weekdayContentColor = FD.TextSecondary,
                    subheadContentColor = FD.TextSecondary,
                    navigationContentColor = FD.TextPrimary,
                    yearContentColor = FD.TextPrimary,
                    currentYearContentColor = FD.Accent,
                    selectedYearContentColor = Color.White,
                    selectedYearContainerColor = FD.Accent,
                    dayContentColor = FD.TextPrimary,
                    selectedDayContentColor = Color.White,
                    selectedDayContainerColor = FD.Accent,
                    todayContentColor = FD.Accent,
                    todayDateBorderColor = FD.Accent,
                ),
            )
            }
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
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val base = flight.departure.best ?: flight.departure.plannedAt
    val depHm = TimeFmt.hm(flight.departure.best, depZone)
    val arrHm = TimeFmt.hm(flight.arrival.best, arrZone, base, depZone)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = isWatched, onClick = onWatchOrOpen),
        shape = RoundedCornerShape(14.dp),
        color = FD.Surface,
        border = BorderStroke(1.dp, FD.Line),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                        color = FD.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
                    )
                    if (!flight.airline.isNullOrBlank()) {
                        Text(
                            text = flight.airline,
                            color = FD.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "${flight.origin.code} $depHm",
                        color = FD.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TnumStyle,
                    )
                    Text(
                        text = "→",
                        color = FD.TextTertiary,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "${flight.destination.code} $arrHm",
                        color = FD.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TnumStyle,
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
                    color = FD.Accent,
                )
            } else if (isWatched) {
                OutlinedButton(
                    onClick = onWatchOrOpen,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, FD.Accent.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = "已关注",
                        color = FD.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Button(
                    onClick = onWatchOrOpen,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FD.Accent,
                        contentColor = Color.White,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = "关注",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
