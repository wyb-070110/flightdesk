package app.flightdesk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ConnectingAirports
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FlightLand
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.flightdesk.data.Phase
import app.flightdesk.data.RouteKind
import app.flightdesk.data.TransferInfo
import app.flightdesk.data.Watched
import app.flightdesk.util.TimeFmt
import app.flightdesk.util.situation
import java.time.LocalDate

internal val TnumStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun PhaseBadge(phase: Phase, modifier: Modifier = Modifier) {
    val pair = FlightTheme.semantic.tone(phase.tone)
    val icon: ImageVector = when (phase) {
        Phase.SCHEDULED -> Icons.Rounded.Schedule
        Phase.BOARDING -> Icons.AutoMirrored.Rounded.Login
        Phase.DEPARTED -> Icons.Rounded.FlightTakeoff
        Phase.ARRIVED -> Icons.Rounded.FlightLand
        Phase.DELAYED -> Icons.Rounded.AccessTime
        Phase.CANCELLED -> Icons.Rounded.Cancel
        else -> Icons.Rounded.Info
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = pair.container,
        contentColor = pair.content,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = phase.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun RouteBadge(kind: RouteKind) {
    val pair = FlightTheme.semantic.route(kind)
    Surface(
        shape = CircleShape,
        color = pair.container,
        contentColor = pair.content,
    ) {
        Text(
            text = kind.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun DelayBadge(minutes: Int?) {
    val text = TimeFmt.delayText(minutes) ?: return
    val warning = FlightTheme.semantic.warning
    Surface(
        shape = CircleShape,
        color = warning.container,
        contentColor = warning.content,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun FlightCard(
    w: Watched,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val flight = w.flight
    val scheme = MaterialTheme.colorScheme
    val semantic = FlightTheme.semantic
    val isCancelled = flight.phase == Phase.CANCELLED
    val depZone = flight.origin.zone
    val arrZone = flight.destination.zone
    val baseInstant = flight.departure.best ?: flight.departure.plannedAt

    val depDelayed = (flight.departure.delayMinutes ?: 0) >= 5 &&
        flight.departure.plannedAt != null &&
        flight.departure.best != null &&
        flight.departure.best != flight.departure.plannedAt

    val arrDelayed = (flight.arrival.delayMinutes ?: 0) >= 5 &&
        flight.arrival.plannedAt != null &&
        flight.arrival.best != null &&
        flight.arrival.best != flight.arrival.plannedAt

    val dateStr = if (baseInstant != null) {
        TimeFmt.dateLabel(baseInstant, depZone)
    } else {
        runCatching { TimeFmt.dateLabel(LocalDate.parse(flight.date)) }.getOrDefault(flight.date)
    }

    val progress = flight.progress().toFloat().coerceIn(0f, 1f)
    val trackColor = if (isCancelled) scheme.outline else semantic.tone(flight.phase.tone).content

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isCancelled) 0.58f else 1f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = if (selected) scheme.secondaryContainer.copy(alpha = 0.55f) else FlightTheme.cardContainer,
        border = if (selected) BorderStroke(1.5.dp, scheme.primary) else null,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 第一行：航班号 + 航司 + 航线标签 + 状态胶囊
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = flight.flightNo,
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 1,
                )
                if (!flight.airline.isNullOrBlank()) {
                    Text(
                        text = flight.airline,
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                RouteBadge(flight.routeKind)
                Spacer(Modifier.weight(1f))
                PhaseBadge(flight.phase)
            }

            // 第二行：大号三字码 + 航迹进度条
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = flight.origin.code,
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.headlineMedium.merge(TnumStyle).copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        ),
                        maxLines = 1,
                    )
                    Text(
                        text = buildString {
                            append(flight.origin.displayName)
                            if (!flight.origin.terminal.isNullOrBlank()) {
                                append(" ")
                                append(flight.origin.terminal)
                            }
                        },
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FlightProgressTrack(
                    progress = progress,
                    activeColor = trackColor,
                    modifier = Modifier.weight(1f),
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = flight.destination.code,
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.headlineMedium.merge(TnumStyle).copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        ),
                        maxLines = 1,
                        textAlign = TextAlign.End,
                    )
                    Text(
                        text = buildString {
                            append(flight.destination.displayName)
                            if (!flight.destination.terminal.isNullOrBlank()) {
                                append(" ")
                                append(flight.destination.terminal)
                            }
                        },
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                    )
                }
            }

            // 第三行：时间区间 + 延误胶囊
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (depDelayed) {
                    Text(
                        text = TimeFmt.hm(flight.departure.plannedAt, depZone),
                        color = scheme.outline,
                        style = MaterialTheme.typography.bodySmall.merge(TnumStyle).copy(
                            textDecoration = TextDecoration.LineThrough,
                        ),
                    )
                    Text(
                        text = TimeFmt.hm(flight.departure.best, depZone),
                        color = semantic.warning.content,
                        style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                    )
                } else {
                    Text(
                        text = TimeFmt.hm(flight.departure.best, depZone),
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                    )
                }

                Text(
                    text = "→",
                    color = scheme.outline,
                    style = MaterialTheme.typography.bodyMedium,
                )

                if (arrDelayed) {
                    Text(
                        text = TimeFmt.hm(flight.arrival.plannedAt, arrZone, baseInstant, depZone),
                        color = scheme.outline,
                        style = MaterialTheme.typography.bodySmall.merge(TnumStyle).copy(
                            textDecoration = TextDecoration.LineThrough,
                        ),
                    )
                    Text(
                        text = TimeFmt.hm(flight.arrival.best, arrZone, baseInstant, depZone),
                        color = semantic.warning.content,
                        style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                    )
                } else {
                    Text(
                        text = TimeFmt.hm(flight.arrival.best, arrZone, baseInstant, depZone),
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.merge(TnumStyle).copy(fontWeight = FontWeight.Bold),
                    )
                }

                Spacer(Modifier.weight(1f))
                DelayBadge(flight.departure.delayMinutes)
            }

            // 第四行：M3 Expressive 内嵌色阶状态条（现状 + 登机口速览 + 日期）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = FlightTheme.innerContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buildString {
                            append(flight.situation())
                            if (!flight.boardingGate.isNullOrBlank()) {
                                append(" · 登机口 ")
                                append(flight.boardingGate)
                            }
                        },
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium.merge(TnumStyle),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = dateStr,
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun TransferConnector(info: TransferInfo, modifier: Modifier = Modifier) {
    val pair = FlightTheme.semantic.tone(info.urgency.tone)
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = pair.container.copy(alpha = if (FlightTheme.semantic.isDark) 0.78f else 0.88f),
        contentColor = pair.content,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ConnectingAirports,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "${info.airportLabel}中转 · ${info.durationText}",
                    style = MaterialTheme.typography.labelLarge.merge(TnumStyle).copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                val sub = listOfNotNull(
                    info.titleText,
                    info.terminalNote,
                ).joinToString(" · ")
                Text(
                    text = sub,
                    color = pair.content.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelSmall.merge(TnumStyle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = CircleShape,
                color = pair.content.copy(alpha = if (FlightTheme.semantic.isDark) 0.22f else 0.14f),
                contentColor = pair.content,
            ) {
                Text(
                    text = info.urgency.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun FlightProgressTrack(
    progress: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val iconSize = 20.dp
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest
    BoxWithConstraints(
        modifier = modifier.height(24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travelWidth = (maxWidth - iconSize).coerceAtLeast(0.dp)
        // 背景轨道
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(trackBg),
        )
        // 已飞进度轨道
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .width(travelWidth * clamped + iconSize / 2)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(activeColor),
            )
        }
        // 飞机图标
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
