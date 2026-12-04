package app.flightdesk.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ConnectingAirports
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flightdesk.data.Flight
import app.flightdesk.data.Phase
import app.flightdesk.data.RouteKind
import app.flightdesk.data.TransferInfo
import app.flightdesk.data.Watched
import app.flightdesk.util.TimeFmt
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

internal val TnumStyle = TextStyle(fontFeatureSettings = "tnum")

/** 状态：彩色小圆点 + 文字（不用胶囊） */
@Composable
fun PhaseBadge(phase: Phase, modifier: Modifier = Modifier) {
    val color = FlightTheme.semantic.tone(phase.tone).content
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        AnimatedText(
            text = phase.label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = color,
        )
    }
}

/** 国内 / 国际等：纯文字，不加底色 */
@Composable
fun RouteBadge(kind: RouteKind) {
    Text(
        text = kind.label,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
        color = FlightTheme.semantic.route(kind).content,
        maxLines = 1,
    )
}

@Composable
fun DelayBadge(minutes: Int?) {
    val text = TimeFmt.delayText(minutes) ?: return
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
        color = FlightTheme.semantic.warning.content,
        maxLines = 1,
    )
}

/** 文字变化时上下淡入淡出（倒计时、状态、时刻刷新） */
@Composable
fun AnimatedText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 3 })
        },
        label = "animatedText",
        modifier = modifier,
    ) { t ->
        Text(t, style = style, color = color, textAlign = textAlign, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** "中国东方航空股份有限公司" → "中国东方航空" */
fun shortAirline(name: String?): String? = name
    ?.replace(Regex("(股份)?有限(责任)?公司$|集团$|Co\\.?,? ?Ltd\\.?$"), "")
    ?.trim()
    ?.takeIf { it.isNotBlank() }

/** 票根上的紧凑倒计时："40 天"、"1 天 5 时"、"3 时 20 分" */
fun compactSpan(d: Duration): String {
    val mins = d.toMinutes().coerceAtLeast(0)
    val days = mins / 1440
    val hours = (mins % 1440) / 60
    val m = mins % 60
    return when {
        days >= 2 -> "$days 天"
        days == 1L -> "1 天 $hours 时"
        hours > 0 -> "$hours 时 $m 分"
        else -> "$m 分"
    }
}

/** 票根第三格：起飞前是倒计时，飞行中是距落地，落地后是行李转盘 */
fun stubStatus(f: Flight, now: Instant = Instant.now()): Pair<String, String> {
    val dep = f.departure.best
    val arr = f.arrival.best
    return when (f.phase) {
        Phase.CANCELLED -> "状态" to "已取消"
        Phase.ARRIVED -> "行李转盘" to (f.baggageClaim?.takeIf { it.isNotBlank() } ?: "已到达")
        Phase.DEPARTED -> "距落地" to (if (arr != null && arr.isAfter(now)) compactSpan(Duration.between(now, arr)) else "飞行中")
        else -> "距起飞" to (if (dep != null && dep.isAfter(now)) compactSpan(Duration.between(now, dep)) else "—")
    }
}

/**
 * 登机牌的一截：上半截底部两角、或下半截顶部两角挖出半圆缺口，
 * 两截上下拼在一起就是一张带撕线缺口的票。
 */
private class TicketPartShape(
    private val corner: Dp,
    private val notch: Dp,
    private val notchAtTop: Boolean,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { corner.toPx() }
        val n = with(density) { notch.toPx() }
        val zero = CornerRadius.Zero
        val round = CornerRadius(r, r)
        val base = Path().apply {
            addRoundRect(
                if (notchAtTop) {
                    RoundRect(0f, 0f, size.width, size.height, zero, zero, round, round)
                } else {
                    RoundRect(0f, 0f, size.width, size.height, round, round, zero, zero)
                },
            )
        }
        val y = if (notchAtTop) 0f else size.height
        val holes = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(Offset(0f, y), n))
            addOval(androidx.compose.ui.geometry.Rect(Offset(size.width, y), n))
        }
        return Outline.Generic(Path.combine(PathOperation.Difference, base, holes))
    }
}

/** 按下时轻微缩小、松手回弹 */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * 登机牌：上面是票面，下面是票根，中间一条虚线撕口和左右两个半圆缺口。
 * 选中时票根变成墨蓝色。
 */
@Composable
fun Ticket(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    corner: Dp = 22.dp,
    bodyPadding: Dp = 18.dp,
    body: @Composable ColumnScope.() -> Unit,
    stub: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val paper = FlightTheme.cardContainer
    val notch = 9.dp
    val interaction = remember { MutableInteractionSource() }
    val stubColor = if (selected) scheme.primary else paper
    val stubContent = if (selected) scheme.onPrimary else scheme.onSurface
    val perforation = if (selected) Color.Transparent else FlightTheme.hairline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .pressScale(interaction)
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Surface(
            shape = remember(corner) { TicketPartShape(corner, notch, notchAtTop = false) },
            color = paper,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(start = bodyPadding, end = bodyPadding, top = bodyPadding, bottom = 14.dp), content = body)
        }
        Surface(
            shape = remember(corner) { TicketPartShape(corner, notch, notchAtTop = true) },
            color = stubColor,
            contentColor = stubContent,
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val inset = notch.toPx() + 6.dp.toPx()
                    drawLine(
                        color = perforation,
                        start = Offset(inset, 0f),
                        end = Offset(size.width - inset, 0f),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                    )
                },
        ) {
            CompositionLocalProvider(LocalStubSelected provides selected) {
                Row(
                    modifier = Modifier.padding(horizontal = bodyPadding, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                    content = stub,
                )
            }
        }
    }
}

private val LocalStubSelected = androidx.compose.runtime.staticCompositionLocalOf { false }

/** 票根里的一格：小标签 + 值 */
@Composable
fun StubCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
    valueColor: Color? = null,
) {
    val selected = LocalStubSelected.current
    val labelColor = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f) else FlightTheme.muted
    val vColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        valueColor != null -> valueColor
        value == "—" -> FlightTheme.muted
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = labelColor, maxLines = 1)
        AnimatedText(
            text = value,
            style = MaterialTheme.typography.titleSmall.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
            color = vColor,
            textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        )
    }
}

/** 票面上的三字码 + 城市 + 时刻 */
@Composable
private fun AirportBlock(
    code: String,
    city: String,
    time: String,
    oldTime: String?,
    timeColor: Color,
    alignEnd: Boolean,
    codeSize: Int,
    cancelled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val align = if (alignEnd) Alignment.End else Alignment.Start
    val ta = if (alignEnd) TextAlign.End else TextAlign.Start
    Column(horizontalAlignment = align) {
        Text(
            text = code,
            color = scheme.onSurface,
            style = TicketDigits.copy(
                fontSize = codeSize.sp,
                lineHeight = (codeSize + 2).sp,
                letterSpacing = 0.5.sp,
                textDecoration = if (cancelled) TextDecoration.LineThrough else TextDecoration.None,
            ),
            maxLines = 1,
        )
        Text(
            text = city,
            color = FlightTheme.muted,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = ta,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (oldTime != null && !alignEnd) StruckTime(oldTime)
            AnimatedText(
                text = time,
                style = TicketDigits.copy(fontSize = 22.sp, lineHeight = 24.sp),
                color = timeColor,
            )
            if (oldTime != null && alignEnd) StruckTime(oldTime)
        }
    }
}

@Composable
private fun StruckTime(t: String) {
    Text(
        text = t,
        color = FlightTheme.muted,
        style = MaterialTheme.typography.labelMedium.merge(TnumStyle).copy(textDecoration = TextDecoration.LineThrough),
        modifier = Modifier.padding(bottom = 2.dp),
    )
}

/** 票面主体：航司行 + 大号三字码航线 + 时刻。首页卡片和详情页共用 */
@Composable
fun TicketRoute(flight: Flight, codeSize: Int = 34, showAirlineRow: Boolean = true) {
    val semantic = FlightTheme.semantic
    val scheme = MaterialTheme.colorScheme
    val isCancelled = flight.phase == Phase.CANCELLED
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val baseInstant = flight.departure.best ?: flight.departure.plannedAt

    fun delayed(t: app.flightdesk.data.Times) = (t.delayMinutes ?: 0) >= 5 &&
        t.plannedAt != null && t.best != null && t.best != t.plannedAt
    val depDelayed = delayed(flight.departure)
    val arrDelayed = delayed(flight.arrival)

    if (showAirlineRow) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AirlineBadge(flight.flightNo, size = 18.dp)
            Text(
                text = flight.flightNo,
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            shortAirline(flight.airline)?.let {
                // 放不下就整段不显示（标志已经说明了航司），不留"中国东…"这种半截字
                var fits by remember(it) { androidx.compose.runtime.mutableStateOf(true) }
                Text(
                    text = it,
                    color = FlightTheme.muted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    onTextLayout = { r -> if (r.hasVisualOverflow) fits = false },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .alpha(if (fits) 1f else 0f),
                )
            }
            Spacer(Modifier.weight(1f))
            PhaseBadge(flight.phase)
        }
        Spacer(Modifier.height(14.dp))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        AirportBlock(
            code = flight.origin.code,
            city = listOfNotNull(flight.origin.displayName, flight.origin.terminal?.takeIf { it.isNotBlank() }).joinToString(" "),
            time = TimeFmt.hm(flight.departure.best, depZone),
            oldTime = if (depDelayed) TimeFmt.hm(flight.departure.plannedAt, depZone) else null,
            timeColor = if (depDelayed) semantic.warning.content else scheme.onSurface,
            alignEnd = false,
            codeSize = codeSize,
            cancelled = isCancelled,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = (codeSize / 2 - 8).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FlightProgressTrack(
                progress = flight.progress().toFloat(),
                activeColor = if (isCancelled) scheme.outline else semantic.tone(flight.phase.tone).content,
                modifier = Modifier.fillMaxWidth(),
            )
            TimeFmt.duration(flight.departure.best, flight.arrival.best)?.let {
                Text(it, color = FlightTheme.muted, style = MaterialTheme.typography.labelSmall.merge(TnumStyle))
            }
        }
        AirportBlock(
            code = flight.destination.code,
            city = listOfNotNull(flight.destination.displayName, flight.destination.terminal?.takeIf { it.isNotBlank() }).joinToString(" "),
            time = TimeFmt.hm(flight.arrival.best, arrZone, baseInstant, depZone),
            oldTime = if (arrDelayed) TimeFmt.hm(flight.arrival.plannedAt, arrZone, baseInstant, depZone) else null,
            timeColor = if (arrDelayed) semantic.warning.content else scheme.onSurface,
            alignEnd = true,
            codeSize = codeSize,
            cancelled = isCancelled,
        )
    }
}

fun flightDateLabel(flight: Flight): String {
    val base = flight.departure.best ?: flight.departure.plannedAt
    return if (base != null) {
        TimeFmt.dateLabel(base, flight.origin.zone)
    } else {
        runCatching { TimeFmt.dateLabel(LocalDate.parse(flight.date)) }.getOrDefault(flight.date)
    }
}

@Composable
fun FlightCard(
    w: Watched,
    onClick: () -> Unit,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val flight = w.flight
    val isCancelled = flight.phase == Phase.CANCELLED
    val (statusLabel, statusValue) = stubStatus(flight)
    Ticket(
        modifier = modifier.alpha(if (isCancelled) 0.6f else 1f),
        selected = selected,
        onClick = onClick,
        body = { TicketRoute(flight) },
        stub = {
            StubCell("日期", flightDateLabel(flight), Modifier.weight(1.15f))
            StubCell("登机口", flight.boardingGate?.takeIf { it.isNotBlank() } ?: "—", Modifier.weight(0.8f))
            StubCell(statusLabel, statusValue, Modifier.weight(1.05f), alignEnd = true)
        },
    )
}

/** 两张票之间的中转提示：一行字 + 状态色小图标，不加底色 */
@Composable
fun TransferConnector(info: TransferInfo, modifier: Modifier = Modifier) {
    val color = FlightTheme.semantic.tone(info.urgency.tone).content
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.ConnectingAirports, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "${info.airportLabel}中转 ${info.durationText} · ${info.urgency.label}",
            style = MaterialTheme.typography.labelLarge.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 航迹：虚线底轨 + 已飞部分实线 + 小飞机 */
@Composable
internal fun FlightProgressTrack(
    progress: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    val target = progress.coerceIn(0f, 1f)
    val clamped by animateFloatAsState(target, tween(600), label = "progress")
    val iconSize = 16.dp
    val trackColor = FlightTheme.hairline
    BoxWithConstraints(
        modifier = modifier.height(18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travelWidth = (maxWidth - iconSize).coerceAtLeast(0.dp)
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            val y = size.height / 2
            drawLine(
                trackColor, Offset(0f, y), Offset(size.width, y),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            )
            val done = (travelWidth.toPx() * clamped) + iconSize.toPx() / 2
            if (clamped > 0f) {
                drawLine(activeColor, Offset(0f, y), Offset(done, y), strokeWidth = 2.dp.toPx())
            }
        }
        Icon(
            imageVector = Icons.Rounded.Flight,
            contentDescription = null,
            tint = activeColor,
            modifier = Modifier
                .offset(x = travelWidth * clamped)
                .size(iconSize)
                .rotate(90f),
        )
    }
}

/** 详情页等处的纸面分区：白底圆角，小标题在里面 */
@Composable
fun Sheet(
    title: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = FlightTheme.cardContainer,
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = FlightTheme.muted,
                        modifier = Modifier.weight(1f),
                    )
                    trailing?.invoke()
                }
                Spacer(Modifier.height(6.dp))
            }
            content()
        }
    }
}

/** 定义列表的一行：左标签右数值，行间发丝线 */
@Composable
fun DefinitionRow(
    label: String,
    value: String,
    divider: Boolean = true,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
) {
    if (divider) HorizontalDivider(thickness = 0.8.dp, color = FlightTheme.hairline)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = FlightTheme.muted,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(end = 16.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            color = valueColor,
            style = MaterialTheme.typography.bodyMedium.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.End,
        )
    }
}

object DateInput {
    private val YMD_COMPACT = Regex("""^(\d{4})(\d{2})(\d{2})$""")
    private val MD_COMPACT = Regex("""^(\d{2})(\d{2})$""")
    private val YMD_SEP = Regex("""^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})日?$""")
    private val MD_SEP = Regex("""^(\d{1,2})[-/.月](\d{1,2})日?$""")

    fun parse(text: String, today: LocalDate): LocalDate? {
        val s = text.trim()
        if (s.isEmpty()) return null
        YMD_COMPACT.matchEntire(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return safeDate(y.toInt(), mo.toInt(), d.toInt())
        }
        MD_COMPACT.matchEntire(s)?.let { m ->
            val (mo, d) = m.destructured
            return safeDate(today.year, mo.toInt(), d.toInt())
        }
        YMD_SEP.matchEntire(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return safeDate(y.toInt(), mo.toInt(), d.toInt())
        }
        MD_SEP.matchEntire(s)?.let { m ->
            val (mo, d) = m.destructured
            return safeDate(today.year, mo.toInt(), d.toInt())
        }
        return null
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()
}
