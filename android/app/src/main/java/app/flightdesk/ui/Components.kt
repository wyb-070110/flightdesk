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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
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
import app.flightdesk.data.Watched
import app.flightdesk.util.TimeFmt
import app.flightdesk.util.situation
import java.time.LocalDate

internal val TnumStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun PhaseBadge(phase: Phase, modifier: Modifier = Modifier) {
    val color = FD.tone(phase.tone)
    val icon: ImageVector = when (phase) {
        Phase.SCHEDULED -> Icons.Default.Schedule
        Phase.BOARDING -> Icons.Default.Login
        Phase.DEPARTED -> Icons.Default.FlightTakeoff
        Phase.ARRIVED -> Icons.Default.FlightLand
        Phase.DELAYED -> Icons.Default.AccessTime
        Phase.CANCELLED -> Icons.Default.Cancel
        else -> Icons.Default.Info
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = phase.label,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun RouteBadge(kind: RouteKind) {
    val color = FD.route(kind)
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.32f)),
    ) {
        Text(
            text = kind.label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun DelayBadge(minutes: Int?) {
    val text = TimeFmt.delayText(minutes) ?: return
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = FD.Orange.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, FD.Orange.copy(alpha = 0.38f)),
    ) {
        Text(
            text = text,
            color = FD.Orange,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = TnumStyle,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun FlightCard(w: Watched, onClick: () -> Unit) {
    val flight = w.flight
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
    val trackColor = if (isCancelled) FD.TextTertiary else FD.tone(flight.phase.tone)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isCancelled) 0.55f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = FD.Surface,
        border = BorderStroke(1.dp, FD.Line),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 第一行：航班号 + 航司 + RouteBadge + 右侧 PhaseBadge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = flight.flightNo,
                    color = FD.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    style = TnumStyle.copy(
                        textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 1,
                )
                if (!flight.airline.isNullOrBlank()) {
                    Text(
                        text = flight.airline,
                        color = FD.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                RouteBadge(flight.routeKind)
                Spacer(Modifier.weight(1f))
                PhaseBadge(flight.phase)
            }

            // 第二行：大号 出发三字码 ——✈—— 到达三字码
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = flight.origin.code,
                        color = FD.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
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
                        color = FD.TextSecondary,
                        fontSize = 11.sp,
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
                        color = FD.TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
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
                        color = FD.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                    )
                }
            }

            // 第三行：出发时间 → 到达时间（延误原计划划线变灰、新时间橙色；跨天 +1）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (depDelayed) {
                    Text(
                        text = TimeFmt.hm(flight.departure.plannedAt, depZone),
                        color = FD.TextTertiary,
                        fontSize = 13.sp,
                        style = TnumStyle.copy(textDecoration = TextDecoration.LineThrough),
                    )
                    Text(
                        text = TimeFmt.hm(flight.departure.best, depZone),
                        color = FD.Orange,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
                    )
                } else {
                    Text(
                        text = TimeFmt.hm(flight.departure.best, depZone),
                        color = FD.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
                    )
                }

                Text(
                    text = "→",
                    color = FD.TextTertiary,
                    fontSize = 14.sp,
                )

                if (arrDelayed) {
                    Text(
                        text = TimeFmt.hm(flight.arrival.plannedAt, arrZone, baseInstant, depZone),
                        color = FD.TextTertiary,
                        fontSize = 13.sp,
                        style = TnumStyle.copy(textDecoration = TextDecoration.LineThrough),
                    )
                    Text(
                        text = TimeFmt.hm(flight.arrival.best, arrZone, baseInstant, depZone),
                        color = FD.Orange,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
                    )
                } else {
                    Text(
                        text = TimeFmt.hm(flight.arrival.best, arrZone, baseInstant, depZone),
                        color = FD.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        style = TnumStyle,
                    )
                }

                Spacer(Modifier.weight(1f))
                DelayBadge(flight.departure.delayMinutes)
            }

            // 第四行：小字 situation() 和日期
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = flight.situation(),
                    color = FD.TextSecondary,
                    fontSize = 12.sp,
                    style = TnumStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = dateStr,
                    color = FD.TextTertiary,
                    fontSize = 12.sp,
                    style = TnumStyle,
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
    val iconSize = 18.dp
    BoxWithConstraints(
        modifier = modifier.height(22.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val travelWidth = (maxWidth - iconSize).coerceAtLeast(0.dp)
        // 背景细线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape)
                .background(FD.Line),
        )
        // 已飞进度线
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .width(travelWidth * clamped + iconSize / 2)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(activeColor),
            )
        }
        // 飞机图标
        Icon(
            imageVector = Icons.Default.Flight,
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
