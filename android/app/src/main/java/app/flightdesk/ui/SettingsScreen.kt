package app.flightdesk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.parseInstant
import app.flightdesk.util.TimeFmt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val status by FlightRepo.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var url by remember { mutableStateOf(FlightRepo.config.value.url) }
    var token by remember { mutableStateOf(FlightRepo.config.value.token) }
    var showToken by remember { mutableStateOf(false) }

    var connecting by remember { mutableStateOf(false) }
    var connectResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var pushing by remember { mutableStateOf(false) }
    var pushResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = FD.Accent,
        unfocusedBorderColor = FD.Line,
        focusedTextColor = FD.TextPrimary,
        unfocusedTextColor = FD.TextPrimary,
        focusedContainerColor = FD.Background,
        unfocusedContainerColor = FD.Background,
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
                        text = "设置",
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 云端连接区
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FD.Surface,
                border = BorderStroke(1.dp, FD.Line),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "云端",
                        color = FD.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )

                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("云端地址") },
                        placeholder = { Text("https://flightdesk.xxx.workers.dev") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("口令") },
                        placeholder = { Text("输入访问口令") },
                        singleLine = true,
                        visualTransformation = if (showToken) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) {
                                        Icons.Default.VisibilityOff
                                    } else {
                                        Icons.Default.Visibility
                                    },
                                    contentDescription = if (showToken) "隐藏口令" else "显示口令",
                                    tint = FD.TextSecondary,
                                )
                            }
                        },
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                connecting = true
                                connectResult = null
                                try {
                                    FlightRepo.saveConfig(url.trim(), token.trim())
                                    val ok = FlightRepo.sync()
                                    connectResult = if (ok) {
                                        true to "连接成功"
                                    } else {
                                        false to (FlightRepo.error.value ?: "连接失败，请检查地址和口令")
                                    }
                                } catch (e: Exception) {
                                    connectResult = false to (e.message ?: "连接失败")
                                } finally {
                                    connecting = false
                                }
                            }
                        },
                        enabled = !connecting && url.isNotBlank() && token.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FD.Accent,
                            contentColor = Color.White,
                            disabledContainerColor = FD.SurfaceHigh,
                            disabledContentColor = FD.TextTertiary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        if (connecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("连接中…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("保存并连接", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    connectResult?.let { (ok, msg) ->
                        Text(
                            text = msg,
                            color = if (ok) FD.Green else FD.Red,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            // 状态区
            status?.let { s ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = FD.Surface,
                    border = BorderStroke(1.dp, FD.Line),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "云端状态",
                            color = FD.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )

                        StatusRow(
                            label = "飞常准 Key",
                            value = if (s.hasVariFlightKey) "已配置" else "未配置",
                            valueColor = if (s.hasVariFlightKey) FD.Green else FD.Orange,
                        )
                        HorizontalDivider(color = FD.Line)
                        StatusRow(
                            label = "推送",
                            value = if (s.pushEnabled) "已开启" else "未开启",
                            valueColor = if (s.pushEnabled) FD.Green else FD.TextSecondary,
                        )
                        HorizontalDivider(color = FD.Line)
                        StatusRow(
                            label = "今日调用",
                            value = "${s.callsToday} / ${s.dailyCallLimit}",
                        )
                        HorizontalDivider(color = FD.Line)
                        StatusRow(
                            label = "刷新间隔",
                            value = "${s.pollMinutes} 分钟",
                        )
                        HorizontalDivider(color = FD.Line)
                        StatusRow(
                            label = "关注数量",
                            value = "${s.watchedCount}",
                        )
                        HorizontalDivider(color = FD.Line)
                        StatusRow(
                            label = "上次定时检查",
                            value = s.lastCron?.at?.let { TimeFmt.relative(parseInstant(it)) } ?: "从未",
                        )
                        if (s.lastCron?.errors?.isNotEmpty() == true) {
                            Text(
                                text = "最近定时检查错误：${s.lastCron.errors.first()}",
                                color = FD.Red,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }

            // 推送测试与说明
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = FD.Surface,
                border = BorderStroke(1.dp, FD.Line),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                pushing = true
                                pushResult = null
                                try {
                                    FlightRepo.testPush()
                                    pushResult = true to "测试推送已发送"
                                } catch (e: Exception) {
                                    pushResult = false to (e.message ?: "发送测试推送失败")
                                } finally {
                                    pushing = false
                                }
                            }
                        },
                        enabled = !pushing,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FD.Accent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        if (pushing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = FD.Accent,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("发送中…", color = FD.Accent, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = FD.Accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("发送测试推送", color = FD.Accent, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    pushResult?.let { (ok, msg) ->
                        Text(
                            text = msg,
                            color = if (ok) FD.Green else FD.Red,
                            fontSize = 13.sp,
                        )
                    }

                    Text(
                        text = "推送由云端通过 ntfy 发送：手机上装 Google Play 版 ntfy 并订阅你的频道。本 app 不在后台运行，不耗电。",
                        color = FD.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    valueColor: Color = FD.TextPrimary,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = FD.TextSecondary,
            fontSize = 13.sp,
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            style = TnumStyle,
        )
    }
}
