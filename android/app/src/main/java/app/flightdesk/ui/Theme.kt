package app.flightdesk.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.flightdesk.data.RouteKind
import app.flightdesk.data.Tone

/** 设计 token：与 Mac 版小组件同一套深蓝夜空色系 */
object FD {
    val Background = Color(0xFF0B1426)
    val Surface = Color(0xFF13203A)
    val SurfaceHigh = Color(0xFF1B2B4B)
    val Line = Color(0x1FFFFFFF)
    val TextPrimary = Color(0xFFF2F5FA)
    val TextSecondary = Color(0xFF9AA8C2)
    val TextTertiary = Color(0xFF66748F)
    val Accent = Color(0xFF4C9BFF)

    val Green = Color(0xFF3DDC97)
    val Orange = Color(0xFFFFB547)
    val Red = Color(0xFFFF6B6B)
    val Blue = Color(0xFF5AB0FF)
    val Gray = Color(0xFFAEB8CC)

    fun tone(t: Tone): Color = when (t) {
        Tone.GREEN -> Green
        Tone.ORANGE -> Orange
        Tone.RED -> Red
        Tone.BLUE -> Blue
        Tone.GRAY -> Gray
    }

    /** 航线类型标签颜色（国内蓝、地区青、国际紫、洲际金，与小组件一致） */
    fun route(k: RouteKind): Color = when (k) {
        RouteKind.DOMESTIC -> Color(0xFF6EA8FF)
        RouteKind.REGIONAL -> Color(0xFF4FD1C5)
        RouteKind.INTERNATIONAL -> Color(0xFFA78BFA)
        RouteKind.INTERCONTINENTAL -> Color(0xFFF2C46D)
    }
}

@Composable
fun FlightDeskTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = FD.Accent,
            onPrimary = Color.White,
            background = FD.Background,
            onBackground = FD.TextPrimary,
            surface = FD.Surface,
            onSurface = FD.TextPrimary,
            surfaceVariant = FD.SurfaceHigh,
            onSurfaceVariant = FD.TextSecondary,
            surfaceContainer = FD.Surface,
            surfaceContainerHigh = FD.SurfaceHigh,
            outline = FD.Line,
            error = FD.Red,
        ),
        content = content,
    )
}
