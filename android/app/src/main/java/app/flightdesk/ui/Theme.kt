package app.flightdesk.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.flightdesk.R
import app.flightdesk.data.RouteKind
import app.flightdesk.data.Tone

/**
 * Android 17 / Material 3 Expressive 语义色对（自适应浅色与深色模式）
 */
@Immutable
data class SemanticPair(
    val container: Color,
    val content: Color,
)

@Immutable
data class FlightSemanticColors(
    val isDark: Boolean,
    val onTime: SemanticPair,
    val warning: SemanticPair,
    val danger: SemanticPair,
    val info: SemanticPair,
    val neutral: SemanticPair,
    val domestic: SemanticPair,
    val regional: SemanticPair,
    val international: SemanticPair,
    val intercontinental: SemanticPair,
) {
    fun tone(t: Tone): SemanticPair = when (t) {
        Tone.GREEN -> onTime
        Tone.ORANGE -> warning
        Tone.RED -> danger
        Tone.BLUE -> info
        Tone.GRAY -> neutral
    }

    fun route(k: RouteKind): SemanticPair = when (k) {
        RouteKind.DOMESTIC -> domestic
        RouteKind.REGIONAL -> regional
        RouteKind.INTERNATIONAL -> international
        RouteKind.INTERCONTINENTAL -> intercontinental
    }
}

private val LightSemanticColors = FlightSemanticColors(
    isDark = false,
    onTime = SemanticPair(container = Color(0xFFD8F5E5), content = Color(0xFF0D6538)),
    warning = SemanticPair(container = Color(0xFFFFEBD2), content = Color(0xFF9A4D00)),
    danger = SemanticPair(container = Color(0xFFFFDAD6), content = Color(0xFFBA1A1A)),
    info = SemanticPair(container = Color(0xFFD7E6FF), content = Color(0xFF0E53A8)),
    neutral = SemanticPair(container = Color(0xFFE6E8EE), content = Color(0xFF454B57)),
    domestic = SemanticPair(container = Color(0xFFDCE8FF), content = Color(0xFF1D4FA6)),
    regional = SemanticPair(container = Color(0xFFD3F2EE), content = Color(0xFF0E6860)),
    international = SemanticPair(container = Color(0xFFE9DFFF), content = Color(0xFF5D34B0)),
    intercontinental = SemanticPair(container = Color(0xFFFFECC9), content = Color(0xFF8A5700)),
)

private val DarkSemanticColors = FlightSemanticColors(
    isDark = true,
    onTime = SemanticPair(container = Color(0xFF133A26), content = Color(0xFF7CE8A9)),
    warning = SemanticPair(container = Color(0xFF462A08), content = Color(0xFFFFC168)),
    danger = SemanticPair(container = Color(0xFF4E1619), content = Color(0xFFFFB4AB)),
    info = SemanticPair(container = Color(0xFF14345C), content = Color(0xFF9ECAFF)),
    neutral = SemanticPair(container = Color(0xFF2B2F38), content = Color(0xFFC3C7D1)),
    domestic = SemanticPair(container = Color(0xFF1A335C), content = Color(0xFFA6C8FF)),
    regional = SemanticPair(container = Color(0xFF113936), content = Color(0xFF7BE0D6)),
    international = SemanticPair(container = Color(0xFF332357), content = Color(0xFFCBB6FF)),
    intercontinental = SemanticPair(container = Color(0xFF44310C), content = Color(0xFFF7D081)),
)

val LocalFlightSemanticColors = staticCompositionLocalOf { LightSemanticColors }

object FlightTheme {
    val semantic: FlightSemanticColors
        @Composable get() = LocalFlightSemanticColors.current

    /** 主页面背景与分组卡片的 Material 3 Expressive 色阶 */
    val pageBackground: Color
        @Composable get() = if (semantic.isDark) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }

    /** 登机牌纸面：不透明，浅色纯白、深色石墨 */
    val cardContainer: Color
        @Composable get() = if (semantic.isDark) Color(0xFF1B1F27) else Color.White

    /** 纸面上的次级底色（表格行、输入框等） */
    val innerContainer: Color
        @Composable get() = if (semantic.isDark) Color(0xFF242934) else Color(0xFFF3F5F9)

    /** 发丝分隔线 */
    val hairline: Color
        @Composable get() = if (semantic.isDark) Color(0xFF323845) else Color(0xFFE6E9F0)

    /** 次要文字（标签） */
    val muted: Color
        @Composable get() = if (semantic.isDark) Color(0xFF9AA1B0) else Color(0xFF7A8191)
}

/** 窄体字：机场三字码、时刻等"票面数字"，用系统自带的 Roboto Condensed，不额外下载字体 */
val CondensedFamily: FontFamily = FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))

/** 窄体粗体：系统字体族里直接取粗体，Compose 给 Typeface 字体族设 FontWeight 不生效 */
val CondensedBoldFamily: FontFamily = FontFamily(
    android.graphics.Typeface.create(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL), 700, false),
)

/** 票面数字样式（三字码、时刻） */
val TicketDigits = TextStyle(
    fontFamily = CondensedBoldFamily,
    fontFeatureSettings = "tnum",
)

/**
 * 全屏动态氛围背景：浅色模式用云海晴空 (bg_app_light)，深色模式用大圆航图 (bg_app_dark)，
 * 底部平滑融入系统页面色阶，保证任意屏幕尺寸下卡片与文字清晰可读。
 */
@Composable
fun FlightAtmosphericBackdrop(modifier: Modifier = Modifier) {
    val isDark = FlightTheme.semantic.isDark
    val baseColor = FlightTheme.pageBackground
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor),
    ) {
        Image(
            painter = painterResource(if (isDark) R.drawable.bg_app_dark else R.drawable.bg_app_light),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
        if (!isDark) {
            // 柔化白天背景顶部边缘线，使状态栏与顶栏过渡自然
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0xFFCDE3FA).copy(alpha = 0.72f),
                            0.14f to Color(0xFFA7D2FA).copy(alpha = 0.25f),
                            0.24f to Color.Transparent,
                        ),
                    ),
            )
        }
        // 底部平滑融入当前主题画布色阶
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.48f to Color.Transparent,
                        0.82f to baseColor.copy(alpha = if (isDark) 0.78f else 0.72f),
                        1.0f to baseColor.copy(alpha = if (isDark) 0.94f else 0.92f),
                    ),
                ),
        )
    }
}

private val ExpressiveLightColorScheme = lightColorScheme(
    primary = Color(0xFF1B5AC6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E4FF),
    onPrimaryContainer = Color(0xFF001B46),
    secondary = Color(0xFF535E74),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E2FC),
    onSecondaryContainer = Color(0xFF101C2E),
    tertiary = Color(0xFF6B538C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEDDCFF),
    onTertiaryContainer = Color(0xFF250E44),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF181B21),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF181B21),
    surfaceVariant = Color(0xFFE0E4EE),
    onSurfaceVariant = Color(0xFF444854),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F5FA),
    surfaceContainer = Color(0xFFECEFF6),
    surfaceContainerHigh = Color(0xFFE6EAF2),
    surfaceContainerHighest = Color(0xFFE0E4EC),
    outline = Color(0xFF747885),
    outlineVariant = Color(0xFFC4C7D4),
)

private val ExpressiveDarkColorScheme = darkColorScheme(
    primary = Color(0xFFADC6FF),
    onPrimary = Color(0xFF002E6E),
    primaryContainer = Color(0xFF00439A),
    onPrimaryContainer = Color(0xFFD8E4FF),
    secondary = Color(0xFFBBC6E0),
    onSecondary = Color(0xFF253044),
    secondaryContainer = Color(0xFF3C475B),
    onSecondaryContainer = Color(0xFFD7E2FC),
    tertiary = Color(0xFFD6BAFB),
    onTertiary = Color(0xFF3B255A),
    tertiaryContainer = Color(0xFF523C73),
    onTertiaryContainer = Color(0xFFEDDCFF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE3E5EC),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE3E5EC),
    surfaceVariant = Color(0xFF434752),
    onSurfaceVariant = Color(0xFFC4C7D3),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C22),
    surfaceContainer = Color(0xFF1D2027),
    surfaceContainerHigh = Color(0xFF272B33),
    surfaceContainerHighest = Color(0xFF32363F),
    outline = Color(0xFF8E919D),
    outlineVariant = Color(0xFF434752),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun FlightDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // 不跟随壁纸取色：登机牌风格需要固定的纸白和墨蓝，否则会被壁纸染成灰蓝色
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ExpressiveDarkColorScheme
        else -> ExpressiveLightColorScheme
    }
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalFlightSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ExpressiveTypography,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}
