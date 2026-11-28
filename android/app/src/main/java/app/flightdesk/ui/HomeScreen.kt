package app.flightdesk.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.MailFlight
import app.flightdesk.util.TimeFmt
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenFlight: (String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val config by FlightRepo.config.collectAsStateWithLifecycle()
    val watched by FlightRepo.watched.collectAsStateWithLifecycle()
    val mail by FlightRepo.mail.collectAsStateWithLifecycle()
    val status by FlightRepo.status.collectAsStateWithLifecycle()
    val repoError by FlightRepo.error.collectAsStateWithLifecycle()
    val syncing by FlightRepo.syncing.collectAsStateWithLifecycle()
    val lastSync by FlightRepo.lastSync.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var resolvingIds by remember { mutableStateOf(setOf<String>()) }
    var localError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = FD.Background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "FlightDesk",
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "设置",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = FD.Background,
                    titleContentColor = FD.TextPrimary,
                    actionIconContentColor = FD.TextSecondary,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onSearch,
                containerColor = FD.Accent,
                contentColor = Color.White,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "查航班",
                    )
                },
                text = {
                    Text(
                        text = "查航班",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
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
                            shape = RoundedCornerShape(16.dp),
                            color = FD.Surface,
                            border = BorderStroke(1.dp, FD.Accent.copy(alpha = 0.4f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloudOff,
                                        contentDescription = null,
                                        tint = FD.Accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "先在设置里连接云端",
                                        color = FD.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Text(
                                    text = "配置云端地址和访问口令后，即可查询并同步你的航班。",
                                    color = FD.TextSecondary,
                                    fontSize = 13.sp,
                                )
                                Button(
                                    onClick = onSettings,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FD.Accent,
                                        contentColor = Color.White,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("去设置")
                                }
                            }
                        }
                    }
                }

                // 邮件里发现的航班
                if (mail.isNotEmpty()) {
                    item(key = "mail_section") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = FD.Surface,
                            border = BorderStroke(1.dp, FD.Line),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Email,
                                        contentDescription = null,
                                        tint = FD.Accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "邮件里发现的航班",
                                        color = FD.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${mail.size}",
                                        color = FD.TextSecondary,
                                        fontSize = 12.sp,
                                        style = TnumStyle,
                                    )
                                }

                                mail.forEachIndexed { idx, m ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = FD.Line)
                                    }
                                    MailFlightRow(
                                        item = m,
                                        busy = m.id in resolvingIds,
                                        onResolve = { accept ->
                                            scope.launch {
                                                resolvingIds = resolvingIds + m.id
                                                localError = null
                                                try {
                                                    FlightRepo.resolveMail(m, accept)
                                                } catch (e: Exception) {
                                                    localError = e.message ?: "处理邮件航班失败"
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
                            shape = RoundedCornerShape(16.dp),
                            color = FD.Surface,
                            border = BorderStroke(1.dp, FD.Line),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FlightTakeoff,
                                    contentDescription = null,
                                    tint = FD.TextTertiary,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = "还没有关注的航班，点右下角查航班",
                                    color = FD.TextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    items(watched, key = { it.id }) { w ->
                        FlightCard(
                            w = w,
                            onClick = { onOpenFlight(w.id) },
                        )
                    }
                }

                // 飞常准 key 未配置提示
                if (status?.hasVariFlightKey == false) {
                    item(key = "no_variflight_key") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = FD.Orange.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FD.Orange.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = FD.Orange,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "云端还没有配置飞常准 key，暂时查不了新航班",
                                    color = FD.Orange,
                                    fontSize = 12.sp,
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
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = footerText,
                            color = FD.TextTertiary,
                            fontSize = 12.sp,
                            style = TnumStyle,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = FD.Red.copy(alpha = 0.15f),
        border = BorderStroke(1.dp, FD.Red.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                color = FD.Red,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "关闭",
                    tint = FD.Red,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MailFlightRow(
    item: MailFlight,
    busy: Boolean,
    onResolve: (Boolean) -> Unit,
) {
    val dateLabel = remember(item.date) {
        runCatching { TimeFmt.dateLabel(LocalDate.parse(item.date)) }.getOrDefault(item.date)
    }
    val routeText = remember(item.dep, item.arr) {
        if (!item.dep.isNullOrBlank() || !item.arr.isNullOrBlank()) {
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
                    color = FD.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    style = TnumStyle,
                )
                Text(
                    text = dateLabel,
                    color = FD.TextSecondary,
                    fontSize = 12.sp,
                    style = TnumStyle,
                )
                if (routeText != null) {
                    Text(
                        text = routeText,
                        color = FD.Blue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        style = TnumStyle,
                    )
                }
            }
            if (!item.subject.isNullOrBlank()) {
                Text(
                    text = item.subject,
                    color = FD.TextTertiary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .size(20.dp),
                strokeWidth = 2.dp,
                color = FD.Accent,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { onResolve(false) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, FD.Line),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(
                        text = "忽略",
                        color = FD.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Button(
                    onClick = { onResolve(true) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FD.Accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.height(32.dp),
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
