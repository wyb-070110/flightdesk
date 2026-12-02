package app.flightdesk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.itemsIndexed
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.MailFlight
import app.flightdesk.data.TransferDetector
import app.flightdesk.util.TimeFmt
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenFlight: (String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    selectedFlightId: String? = null,
    showTopSettings: Boolean = true,
    showFab: Boolean = true,
) {
    val config by FlightRepo.config.collectAsStateWithLifecycle()
    val watched by FlightRepo.watched.collectAsStateWithLifecycle()
    val mail by FlightRepo.mail.collectAsStateWithLifecycle()
    val status by FlightRepo.status.collectAsStateWithLifecycle()
    val repoError by FlightRepo.error.collectAsStateWithLifecycle()
    val syncing by FlightRepo.syncing.collectAsStateWithLifecycle()
    val lastSync by FlightRepo.lastSync.collectAsStateWithLifecycle()

    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val scope = rememberCoroutineScope()
    var resolvingIds by remember { mutableStateOf(setOf<String>()) }
    var localError by remember { mutableStateOf<String?>(null) }
    var mailErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    val watchedGroups = remember(watched) {
        val out = mutableListOf<MutableList<Pair<app.flightdesk.data.Watched, app.flightdesk.data.TransferInfo?>>>()
        watched.forEachIndexed { idx, w ->
            val transfer = if (idx > 0) {
                TransferDetector.between(watched[idx - 1].flight, w.flight)
            } else {
                null
            }
            if (transfer != null && out.isNotEmpty()) {
                out.last().add(w to transfer)
            } else {
                out.add(mutableListOf(w to null))
            }
        }
        out
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "FlightDesk",
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    if (showTopSettings) {
                        FilledTonalIconButton(
                            onClick = onSettings,
                            modifier = Modifier.padding(end = 8.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = scheme.surfaceContainerHighest.copy(alpha = 0.85f),
                                contentColor = scheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "设置",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    scrolledContainerColor = scheme.surfaceContainer.copy(alpha = 0.92f),
                    titleContentColor = scheme.onSurface,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(
                    onClick = onSearch,
                    shape = CircleShape,
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "查航班",
                        )
                    },
                    text = {
                        Text(
                            text = "查航班",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = syncing,
            onRefresh = {
                scope.launch {
                    localError = null
                    try {
                        FlightRepo.sync()
                    } catch (e: Exception) {
                        localError = e.message ?: "同步失败"
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 云端错误提示条
                val activeError = repoError ?: localError
                if (activeError != null) {
                    item(key = "error_banner") {
                        ErrorBanner(
                            message = activeError,
                            onDismiss = {
                                if (repoError != null) FlightRepo.clearError()
                                localError = null
                            },
                        )
                    }
                }

                // 未连接云端引导卡片
                if (!config.isComplete) {
                    item(key = "cloud_setup_card") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = scheme.primaryContainer,
                            contentColor = scheme.onPrimaryContainer,
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = scheme.primary.copy(alpha = 0.14f),
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.CloudOff,
                                                contentDescription = null,
                                                tint = scheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = "先在设置里连接云端",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                }
                                Text(
                                    text = "配置云端地址和访问口令后，即可查询并同步你的航班。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.82f),
                                )
                                Button(
                                    onClick = onSettings,
                                    shape = CircleShape,
                                ) {
                                    Text("去设置")
                                }
                            }
                        }
                    }
                }

                // 邮件 / 短信里发现的航班，等确认
                if (mail.isNotEmpty()) {
                    item(key = "mail_section") {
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
                                    Icon(
                                        imageVector = Icons.Rounded.Email,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "待确认的航班",
                                        color = scheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = scheme.secondaryContainer,
                                        contentColor = scheme.onSecondaryContainer,
                                    ) {
                                        Text(
                                            text = "${mail.size}",
                                            style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                mail.forEachIndexed { idx, m ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                    MailFlightRow(
                                        item = m,
                                        busy = m.id in resolvingIds,
                                        error = mailErrors[m.id],
                                        onResolve = { accept ->
                                            scope.launch {
                                                resolvingIds = resolvingIds + m.id
                                                mailErrors = mailErrors - m.id
                                                try {
                                                    FlightRepo.resolveMail(m, accept)
                                                } catch (e: Exception) {
                                                    // 错误就显示在这一条下面（顶部提示条可能在屏幕外，看起来像没反应）
                                                    mailErrors = mailErrors + (m.id to (e.message ?: "处理失败，请稍后再试"))
                                                } finally {
                                                    resolvingIds = resolvingIds - m.id
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // 关注列表
                if (watched.isEmpty()) {
                    item(key = "empty_watched") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = FlightTheme.cardContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = scheme.secondaryContainer,
                                    modifier = Modifier.size(64.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.FlightTakeoff,
                                            contentDescription = null,
                                            tint = scheme.onSecondaryContainer,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "还没有关注的航班",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (showFab) {
                                        "点击右下角「查航班」，按航班号或航线添加行程"
                                    } else {
                                        "点击左侧「查航班」，按航班号或航线添加行程"
                                    },
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    items(watchedGroups, key = { it.first().first.id }) { group ->
                        // 同一中转行程组内 spacing = 0，使中转小条紧贴上下两张行程卡且固定比例不变
                        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            group.forEach { (w, transfer) ->
                                if (transfer != null) {
                                    TransferConnector(info = transfer)
                                }
                                FlightCard(
                                    w = w,
                                    onClick = { onOpenFlight(w.id) },
                                    selected = selectedFlightId == w.id,
                                )
                            }
                        }
                    }
                }

                // 飞常准 key 未配置提示
                if (status?.hasVariFlightKey == false) {
                    item(key = "no_variflight_key") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = semantic.warning.container,
                            contentColor = semantic.warning.content,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "云端还没有配置飞常准 key，暂时查不了新航班",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                )
                            }
                        }
                    }
                }

                // 底部同步与额度信息
                item(key = "footer") {
                    val footerText = buildString {
                        append("上次同步 ")
                        append(TimeFmt.relative(lastSync))
                        status?.let { s ->
                            append(" · 今日调用 ")
                            append(s.callsToday)
                            append("/")
                            append(s.dailyCallLimit)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = footerText,
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun MailFlightRow(
    item: MailFlight,
    busy: Boolean,
    error: String? = null,
    onResolve: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dateLabel = remember(item.date) {
        runCatching { TimeFmt.dateLabel(LocalDate.parse(item.date)) }.getOrDefault(item.date)
    }
    val routeText = remember(item.dep, item.arr, item.source) {
        // 短信的摘要里已经写了起降城市，不再重复显示三字码
        if (item.source != "sms" && (!item.dep.isNullOrBlank() || !item.arr.isNullOrBlank())) {
            "${item.dep ?: "?"} → ${item.arr ?: "?"}"
        } else {
            null
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.flightNo,
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleSmall.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = dateLabel,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                )
                if (routeText != null) {
                    Text(
                        text = routeText,
                        maxLines = 1,
                        softWrap = false,
                        color = scheme.primary,
                        style = MaterialTheme.typography.labelSmall.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
            if (!item.subject.isNullOrBlank()) {
                Text(
                    text = item.subject,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (error != null) {
                Text(
                    text = error,
                    color = scheme.error,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                )
            }
        }

        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(
                    onClick = { onResolve(false) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    shape = CircleShape,
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = "忽略",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Button(
                    onClick = { onResolve(true) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    shape = CircleShape,
                    modifier = Modifier.height(34.dp),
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
