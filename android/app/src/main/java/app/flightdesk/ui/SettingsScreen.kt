package app.flightdesk.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.parseInstant
import app.flightdesk.push.DeviceRegistrar
import app.flightdesk.push.PushSetup
import app.flightdesk.sms.SmsImport
import app.flightdesk.data.AppRelease
import app.flightdesk.update.AppUpdate
import app.flightdesk.util.TimeFmt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    isExpanded: Boolean = false,
    showBackButton: Boolean = true,
) {
    val status by FlightRepo.status.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    var url by remember { mutableStateOf(FlightRepo.config.value.url) }
    var token by remember { mutableStateOf(FlightRepo.config.value.token) }
    var showToken by remember { mutableStateOf(false) }

    var connecting by remember { mutableStateOf(false) }
    var connectResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    var pushing by remember { mutableStateOf(false) }
    var pushResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = FlightTheme.innerContainer,
        unfocusedContainerColor = FlightTheme.innerContainer,
        focusedBorderColor = scheme.primary,
        unfocusedBorderColor = scheme.outlineVariant.copy(alpha = 0.5f),
    )

    val connectionCard: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FlightTheme.cardContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "云端连接",
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.labelLarge,
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("云端地址") },
                    placeholder = { Text("https://flightdesk.xxx.workers.dev") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    shape = RoundedCornerShape(16.dp),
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
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showToken) "隐藏口令" else "显示口令",
                            )
                        }
                    },
                    colors = fieldColors,
                    shape = RoundedCornerShape(16.dp),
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
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    if (connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = scheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("连接中…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text("保存并连接", style = MaterialTheme.typography.labelLarge)
                    }
                }

                connectResult?.let { (ok, msg) ->
                    val pair = if (ok) semantic.onTime else semantic.danger
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = pair.container,
                        contentColor = pair.content,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }

    val statusCard: @Composable () -> Unit = {
        status?.let { s ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = FlightTheme.cardContainer,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "云端状态",
                        color = FlightTheme.muted,
                        style = MaterialTheme.typography.labelLarge,
                    )

                    val dividerColor = scheme.outlineVariant.copy(alpha = 0.45f)

                    StatusRow(
                        label = "飞常准 Key",
                        value = if (s.hasVariFlightKey) "已配置" else "未配置",
                        valueColor = if (s.hasVariFlightKey) semantic.onTime.content else semantic.warning.content,
                    )
                    HorizontalDivider(color = dividerColor)
                    StatusRow(
                        label = "推送",
                        value = if (s.pushEnabled) "已开启" else "未开启",
                        valueColor = if (s.pushEnabled) semantic.onTime.content else scheme.onSurfaceVariant,
                    )
                    HorizontalDivider(color = dividerColor)
                    StatusRow(
                        label = "今日调用",
                        value = "${s.callsToday} / ${s.dailyCallLimit}",
                    )
                    HorizontalDivider(color = dividerColor)
                    StatusRow(
                        label = "刷新间隔",
                        value = "${s.pollMinutes} 分钟",
                    )
                    HorizontalDivider(color = dividerColor)
                    StatusRow(
                        label = "关注数量",
                        value = "${s.watchedCount}",
                    )
                    HorizontalDivider(color = dividerColor)
                    StatusRow(
                        label = "上次定时检查",
                        value = s.lastCron?.at?.let { TimeFmt.relative(parseInstant(it)) } ?: "从未",
                    )
                    if (s.lastCron?.errors?.isNotEmpty() == true) {
                        Text(
                            text = "最近定时检查错误：${s.lastCron.errors.first()}",
                            color = scheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }

    val pushCard: @Composable () -> Unit = {
        val context = LocalContext.current
        val fcmReady = remember { PushSetup.isAvailable(context) }
        var registering by remember { mutableStateOf(false) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FlightTheme.cardContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "消息推送（Google FCM）",
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.labelLarge,
                )

                StatusRow(
                    label = "谷歌推送 (FCM)",
                    value = if (fcmReady) "已接入" else "未配置",
                    valueColor = if (fcmReady) semantic.onTime.content else semantic.warning.content,
                )

                if (fcmReady) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                registering = true
                                pushResult = null
                                try {
                                    DeviceRegistrar.forget(context)
                                    PushSetup.registerCurrentToken(context)
                                    pushResult = true to "FCM 设备令牌已注册到云端"
                                } catch (e: Exception) {
                                    pushResult = false to (e.message ?: "注册 FCM 令牌失败")
                                } finally {
                                    registering = false
                                }
                            }
                        },
                        enabled = !registering && FlightRepo.config.value.isComplete,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        if (registering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("注册中…", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text("刷新并注册 FCM 推送令牌", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                FilledTonalButton(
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
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    if (pushing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("发送中…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("发送测试推送", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (PushSetup.isSamsung) {
                    FilledTonalButton(
                        onClick = { PushSetup.openNeverSleepingApps(context) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                    ) {
                        Text("三星防休眠：加入「永不休眠应用」", style = MaterialTheme.typography.labelLarge)
                    }
                }

                pushResult?.let { (ok, msg) ->
                    val pair = if (ok) semantic.onTime else semantic.danger
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = pair.container,
                        contentColor = pair.content,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }

                Text(
                    text = if (fcmReady) {
                        "已接入 Firebase Cloud Messaging 谷歌推送：航班起降、延误或登机口变更时由云端直推到系统通知栏，无需后台常驻。"
                    } else {
                        "推送由云端通过 ntfy 发送：手机上装 Google Play 版 ntfy 并订阅你的频道。本 app 不在后台运行，不耗电。"
                    },
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    val smsCard: @Composable () -> Unit = {
        val context = LocalContext.current
        var enabled by remember { mutableStateOf(SmsImport.isEnabled(context) && SmsImport.hasPermission(context)) }
        var scanning by remember { mutableStateOf(false) }
        var smsResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
        var denied by remember { mutableStateOf(false) }

        fun scan() {
            scope.launch {
                scanning = true
                smsResult = null
                try {
                    val r = SmsImport.scanInbox(context)
                    smsResult = true to when {
                        r.found == 0 -> "最近 60 天的短信里没有找到还没起飞的航班。以后收到出票短信会自动识别。"
                        r.added > 0 -> "找到 ${r.found} 个航班，${r.added} 个已交给云端自动关注（查不到的会放进首页「待确认的航班」）"
                        else -> "找到 ${r.found} 个航班，之前都已经关注或处理过，没有新的"
                    }
                } catch (e: Exception) {
                    smsResult = false to (e.message ?: "扫描短信失败")
                } finally {
                    scanning = false
                }
            }
        }

        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res.values.all { it }) {
                denied = false
                SmsImport.setEnabled(context, true)
                enabled = true
                scan()
            } else {
                denied = true
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FlightTheme.cardContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "短信导入",
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.labelLarge,
                )
                StatusRow(
                    label = "识别出票短信",
                    value = if (enabled) "已开启" else "未开启",
                    valueColor = if (enabled) semantic.onTime.content else scheme.onSurfaceVariant,
                )

                if (!enabled) {
                    Button(
                        onClick = { launcher.launch(SmsImport.PERMISSIONS) },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("开启短信识别", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    FilledTonalButton(
                        onClick = { scan() },
                        enabled = !scanning && FlightRepo.config.value.isComplete,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        if (scanning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("扫描中…", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text("重新扫描最近 60 天短信", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    FilledTonalButton(
                        onClick = { SmsImport.setEnabled(context, false); enabled = false; smsResult = null },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Text("关闭短信识别", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (denied) {
                    Text(
                        text = "没有拿到短信权限。三星等手机对不是从应用商店安装的 app 会限制短信权限：" +
                            "打开「应用信息」→ 右上角「⋮」→「允许受限设置」，再回来点「开启短信识别」。",
                        color = semantic.warning.content,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    FilledTonalButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Text("打开应用信息", style = MaterialTheme.typography.labelLarge)
                    }
                }

                smsResult?.let { (ok, msg) ->
                    val pair = if (ok) semantic.onTime else semantic.danger
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = pair.container,
                        contentColor = pair.content,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }

                Text(
                    text = "收到航司或订票平台的出票短信时，用固定规则找出航班号、日期和起降城市（不用 AI），" +
                        "云端直接关注（飞常准查不到时放进首页「待确认的航班」）。短信原文不出手机，只上传航班号、日期、起降地。",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    val updateCard: @Composable () -> Unit = {
        val context = LocalContext.current
        var checking by remember { mutableStateOf(false) }
        var release by remember { mutableStateOf<AppRelease?>(null) }
        var step by remember { mutableStateOf<AppUpdate.Step?>(null) }
        var updateMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = FlightTheme.cardContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = "应用更新", color = FlightTheme.muted, style = MaterialTheme.typography.labelLarge)
                StatusRow(label = "当前版本", value = AppUpdate.currentVersionName(context))

                val rel = release
                if (rel == null) {
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                checking = true
                                updateMsg = null
                                try {
                                    release = AppUpdate.check(context)
                                    if (release == null) updateMsg = true to "已经是最新版"
                                } catch (e: Exception) {
                                    updateMsg = false to (e.message ?: "检查更新失败")
                                } finally {
                                    checking = false
                                }
                            }
                        },
                        enabled = !checking && FlightRepo.config.value.isComplete,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        if (checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("检查中…", style = MaterialTheme.typography.labelLarge)
                        } else {
                            Text("检查更新", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else {
                    val st = step
                    val ready = remember(rel, st) { AppUpdate.downloaded(context, rel) != null }
                    Button(
                        onClick = {
                            if (!AppUpdate.ensureInstallAllowed(context)) {
                                updateMsg = false to "请在刚打开的系统设置里允许「安装未知应用」，回来再点一次"
                                return@Button
                            }
                            scope.launch {
                                updateMsg = null
                                try {
                                    AppUpdate.downloadAndInstall(context, rel) { s -> step = s }
                                    updateMsg = true to "请在系统弹窗里点「更新」"
                                } catch (e: Exception) {
                                    updateMsg = false to (e.message ?: "更新失败")
                                } finally {
                                    step = null
                                }
                            }
                        },
                        enabled = st == null,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        val mb = { b: Long -> "%.1f".format(b / 1_048_576f) }
                        val label = when (st) {
                            null -> if (ready) "安装 ${rel.versionName}（已下载好）"
                                else "下载并安装 ${rel.versionName}" + (rel.size?.let { " · ${mb(it)} MB" } ?: "")
                            AppUpdate.Step.Connecting -> "正在连接云端…"
                            is AppUpdate.Step.Downloading ->
                                if (st.total > 0) "下载中 ${(st.done * 100 / st.total).toInt()}% · ${mb(st.done)} / ${mb(st.total)} MB"
                                else "下载中 ${mb(st.done)} MB"
                            AppUpdate.Step.Verifying -> "正在核对签名…"
                            AppUpdate.Step.WaitingForInstaller -> "等待系统安装…"
                        }
                        if (st == AppUpdate.Step.Connecting || st == AppUpdate.Step.Verifying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(label, style = MaterialTheme.typography.labelLarge)
                    }
                    if (st is AppUpdate.Step.Downloading && st.total > 0) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (st.done.toFloat() / st.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                updateMsg?.let { (ok, msg) ->
                    val pair = if (ok) semantic.onTime else semantic.danger
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = pair.container,
                        contentColor = pair.content,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }

                Text(
                    text = "新版放在 Google Drive「FlightDesk 安装包」文件夹，由云端转发下载，不用公开分享。" +
                        "后台每 6 小时检查一次，发现新版会先在后台下载好再通知你；安装前会核对签名，安卓要求每次在系统弹窗里点一下「更新」。",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "设置",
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
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = scheme.surfaceContainer.copy(alpha = 0.92f),
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        if (isExpanded) {
            // 主屏展开态：双栏设置面板，避免表单过度拉伸
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    connectionCard()
                    pushCard()
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    statusCard()
                    smsCard()
                    updateCard()
                }
            }
        } else {
            // 副屏折叠态：单栏竖向滚动
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                connectionCard()
                statusCard()
                pushCard()
                smsCard()
                updateCard()
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = value,
            color = valueColor,
            style = MaterialTheme.typography.bodyMedium.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
        )
    }
}
