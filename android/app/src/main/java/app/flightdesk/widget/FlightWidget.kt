package app.flightdesk.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.flightdesk.MainActivity
import app.flightdesk.R
import app.flightdesk.data.AirlineBrands
import app.flightdesk.data.Flight
import app.flightdesk.data.FlightRepo
import app.flightdesk.data.Phase
import app.flightdesk.data.RouteKind
import app.flightdesk.data.Watched
import app.flightdesk.util.TimeFmt
import app.flightdesk.util.situation
import java.time.Instant

/**
 * 桌面小组件，视觉规范见 mac/FlightDesk/design/widget/DESIGN-widget.md（与 Mac 版共用）：
 * 场景位图背景 + 上下暗角；小 2×2 / 中 4×2 / 大 4×4（大号再列最多 3 个其他航班）。
 */
open class FlightWidget : GlanceAppWidget() {
    // Exact：拿到小组件的真实尺寸（Responsive 只给命中的档位尺寸，大号会算错能放几行）
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        FlightRepo.init(context)
        // 先在后台把要显示的航司 / 联盟小图标准备好（Glance 组合里不能做 I/O）
        val list = FlightRepo.watched.value
        val px = (14 * context.resources.displayMetrics.density).toInt()
        val brands = list.map { it.flight.flightNo }.distinctBy { AirlineBrands.code(it) }.take(6).associate { no ->
            val alliance = runCatching { AirlineBrands.alliance(context, no) }.getOrNull()
            AirlineBrands.code(no) to (runCatching { AirlineBrands.airlineIcon(context, no, px) }.getOrNull() to
                alliance?.let { runCatching { AirlineBrands.allianceIcon(context, it.first, px) }.getOrNull() })
        }
        provideContent {
            CompositionLocalProvider(LocalBrands provides brands) {
                WidgetContent(FlightRepo.watched.value)
            }
        }
    }

    companion object {
        // 尺寸取自安卓官方文档的 2×2 / 4×2 / 4×4（见 design/widget/android/ANDROID-NOTES.md）
        val SMALL = DpSize(130.dp, 117.dp)
        val MEDIUM = DpSize(276.dp, 117.dp)
        val LARGE = DpSize(276.dp, 249.dp)

        /** 刷新桌面上所有 FlightDesk 小组件（小 / 中 / 大三种入口的全部实例） */
        suspend fun refreshAll(context: Context) {
            // updateAll 按具体类查找实例，所以三个子类分别刷新
            FlightWidgetSmall().updateAll(context)
            FlightWidget().updateAll(context)
            FlightWidgetLarge().updateAll(context)
        }
    }
}

/**
 * 小组件列表里的三个入口：小 2×2 / 中 4×2 / 大 4×4。
 * 显示逻辑完全一样（都按实际尺寸自适应），只是默认尺寸和预览不同；放上桌面后都能自由缩放。
 * 用不同的子类是为了让 refreshAll 能找到每个入口的实例。
 */
class FlightWidgetSmall : FlightWidget()
class FlightWidgetLarge : FlightWidget()

/** 中号（4×2）：沿用最早的类名，已经放在桌面上的长条小组件不会失效 */
class FlightWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlightWidget()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.schedule(context)
    }
}

/** 小号（2×2） */
class FlightWidgetSmallReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlightWidgetSmall()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.schedule(context)
    }
}

/** 大号（4×4） */
class FlightWidgetLargeReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlightWidgetLarge()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.schedule(context)
    }
}

// ───────────────────────── 颜色（design/widget/android/colors.xml） ─────────────────────────

private object W {
    val Primary = Color(0xFFFFFFFF)
    val Secondary = Color(0xD9E2E8F0)
    val Tertiary = Color(0xA6CBD5E1)
    val Strike = Color(0x9994A3B8)
    val DelayHighlight = Color(0xFFFCD34D)
    val NextDay = Color(0xF2FDE68A)
    val RowGlass = Color(0x750B1224)
    val CancelledVeil = Color(0xB8272E3B)

    fun statusFg(p: Phase) = when (p) {
        Phase.CHECK_IN, Phase.BOARDING, Phase.BOARDING_CLOSED -> Color(0xFF38BDF8)
        Phase.DEPARTED -> Color(0xFF34D399)
        Phase.ARRIVED -> Color(0xFF4ADE80)
        Phase.DELAYED, Phase.DIVERTED, Phase.RETURNED -> Color(0xFFFBBF24)
        Phase.CANCELLED -> Color(0xFFF87171)
        else -> Color(0xFFE2E8F0)
    }

    fun statusBg(p: Phase) = when (p) {
        Phase.CHECK_IN, Phase.BOARDING, Phase.BOARDING_CLOSED -> Color(0xD90C4A6E)
        Phase.DEPARTED -> Color(0xD9064E3B)
        Phase.ARRIVED -> Color(0xD914532D)
        Phase.DELAYED, Phase.DIVERTED, Phase.RETURNED -> Color(0xE078350F)
        Phase.CANCELLED -> Color(0xE67F1D1D)
        else -> Color(0xC71E293B)
    }

    fun categoryBg(k: RouteKind) = when (k) {
        RouteKind.DOMESTIC -> Color(0x4738BDF8)
        RouteKind.REGIONAL -> Color(0x472DD4BF)
        RouteKind.INTERNATIONAL -> Color(0x4DA78BFA)
        RouteKind.INTERCONTINENTAL -> Color(0x52F59E0B)
    }
}

private fun c(color: Color) = ColorProvider(color)
private fun style(color: Color, size: TextUnit, bold: Boolean = false, strike: Boolean = false) = TextStyle(
    color = c(color), fontSize = size,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    textDecoration = if (strike) TextDecoration.LineThrough else null,
)

// ───────────────────────── 选图规则（DESIGN 5.1） ─────────────────────────

private fun sceneRes(f: Flight?, now: Instant): Int {
    if (f == null) return R.drawable.scene_night_short
    val long = f.routeKind == RouteKind.INTERNATIONAL || f.routeKind == RouteKind.INTERCONTINENTAL
    val hour = (f.departure.best ?: now).atZone(f.origin.zone).hour
    return when (hour) {
        in 5..7 -> if (long) R.drawable.scene_dawn_long else R.drawable.scene_dawn_short
        in 8..16 -> if (long) R.drawable.scene_day_long else R.drawable.scene_day_short
        in 17..19 -> if (long) R.drawable.scene_dusk_long else R.drawable.scene_dusk_short
        else -> if (long) R.drawable.scene_night_long else R.drawable.scene_night_short
    }
}

private fun statusText(f: Flight): String {
    val d = f.departure.delayMinutes
    return if (f.phase == Phase.DELAYED && d != null && d > 0) "${f.phase.label} · ${TimeFmt.delayText(d) ?: ""}".trimEnd(' ', '·') else f.phase.label
}

private val Flight.isDelayedShown: Boolean
    get() {
        val d = departure.delayMinutes ?: return false
        return departure.plannedAt != null && (phase == Phase.DELAYED || d >= 15)
    }

// ───────────────────────── 布局 ─────────────────────────

@Composable
private fun WidgetContent(list: List<Watched>) {
    val now = Instant.now()
    val main = list.firstOrNull { !it.flight.phase.isFinished } ?: list.firstOrNull()
    val size = LocalSize.current
    val f = main?.flight
    val open = if (f != null) actionStartActivity<MainActivity>(actionParametersOf(FLIGHT_ID to f.key))
    else actionStartActivity<MainActivity>()

    Box(GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(android.R.dimen.system_app_widget_background_radius).clickable(open)) {
        Image(ImageProvider(sceneRes(f, now)), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(GlanceModifier.fillMaxSize()) {
            Image(ImageProvider(R.drawable.widget_scrim_top), null, GlanceModifier.fillMaxWidth().height(60.dp), contentScale = ContentScale.FillBounds)
            Spacer(GlanceModifier.defaultWeight())
            Image(ImageProvider(R.drawable.widget_scrim_bottom), null, GlanceModifier.fillMaxWidth().height(80.dp), contentScale = ContentScale.FillBounds)
        }
        if (f?.phase == Phase.CANCELLED) Box(GlanceModifier.fillMaxSize().background(c(W.CancelledVeil))) {}

        Column(GlanceModifier.fillMaxSize().padding(14.dp)) {
            when {
                f == null -> Empty()
                size.width < MEDIUM_MIN -> Small(f, now)
                size.height < LARGE_MIN -> Medium(f, now)
                else -> {
                    Medium(f, now, GlanceModifier.fillMaxWidth().height(150.dp))
                    // 主航班区 150dp + 标题行约 26dp，每行 44dp：放得下几行就显示几行，不截半行
                    val rows = ((size.height.value - 28f - 150f - 26f) / 44f).toInt().coerceIn(0, 3)
                    Others(list.filterNot { it === main }, now, rows)
                }
            }
        }
    }
}

private val MEDIUM_MIN = 240.dp
private val LARGE_MIN = 220.dp

@Composable
private fun Empty() {
    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("FlightDesk", style = style(W.Primary, 15.sp, bold = true))
        Spacer(GlanceModifier.height(4.dp))
        Text("还没有关注的航班", style = style(W.Secondary, 12.sp))
    }
}

@Composable
private fun Header(f: Flight, showAirline: Boolean) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(f.flightNo, style = style(W.Primary, 14.sp, bold = true, strike = f.phase == Phase.CANCELLED))
        val airline = shortAirline(f.airline)
        if (showAirline && airline != null) {
            Spacer(GlanceModifier.width(6.dp))
            Text(airline, style = style(W.Secondary, 11.sp), maxLines = 1)
        }
        // 航司标志 + 联盟图标（白色圆角底，已在 provideGlance 里画好）
        LocalBrands.current[AirlineBrands.code(f.flightNo)]?.let { (logo, alliance) ->
            listOfNotNull(logo, if (showAirline) alliance else null).forEach { bmp ->
                Spacer(GlanceModifier.width(4.dp))
                Image(ImageProvider(bmp), null, GlanceModifier.size(14.dp))
            }
        }
        Spacer(GlanceModifier.width(6.dp))
        Chip(f.routeKind.label, W.Primary, W.categoryBg(f.routeKind))
        if (showAirline) {
            Spacer(GlanceModifier.defaultWeight())
            Chip(statusText(f), W.statusFg(f.phase), W.statusBg(f.phase))
        }
    }
}

@Composable
private fun Chip(text: String, fg: Color, bg: Color) {
    Box(GlanceModifier.background(c(bg)).cornerRadius(8.dp).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, style = style(fg, 10.sp, bold = true), maxLines = 1)
    }
}

/** 出发时间：延误时原计划划线 + 新时间高亮 */
@Composable
private fun DepTime(f: Flight, size: TextUnit) {
    val zone = f.origin.zone
    if (f.isDelayedShown) {
        Text(TimeFmt.hm(f.departure.plannedAt, zone), style = style(W.Strike, (size.value * 0.62f).sp, strike = true))
        Spacer(GlanceModifier.width(4.dp))
        Text(TimeFmt.hm(f.departure.best, zone), style = style(W.DelayHighlight, size, bold = true))
    } else {
        Text(TimeFmt.hm(f.departure.best, zone), style = style(W.Primary, size, bold = true, strike = f.phase == Phase.CANCELLED))
    }
}

/** 到达时间：跨天加 +1 */
@Composable
private fun ArrTime(f: Flight, size: TextUnit) {
    val off = TimeFmt.dayOffset(f.arrival.best, f.destination.zone, f.departure.plannedAt ?: f.departure.best, f.origin.zone)
    val color = if (f.isDelayedShown) W.DelayHighlight else W.Primary
    Text(TimeFmt.hm(f.arrival.best, f.destination.zone), style = style(color, size, bold = true, strike = f.phase == Phase.CANCELLED))
    if (off != 0) Text(if (off > 0) "+$off" else "$off", style = style(W.NextDay, 9.sp, bold = true))
}

@Composable
private fun ColumnScope.Small(f: Flight, now: Instant) {
    val ctx = LocalContext.current
    Header(f, showAirline = false)
    Spacer(GlanceModifier.height(4.dp))
    Chip(statusText(f), W.statusFg(f.phase), W.statusBg(f.phase))
    Spacer(GlanceModifier.defaultWeight())
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(f.origin.code, style = style(W.Primary, 16.sp, bold = true))
        Image(ImageProvider(routeBitmap(ctx, 46, f, now)), null, GlanceModifier.defaultWeight().height(14.dp).padding(horizontal = 3.dp), contentScale = ContentScale.Fit)
        Text(f.destination.code, style = style(W.Primary, 16.sp, bold = true))
    }
    Spacer(GlanceModifier.defaultWeight())
    Row(verticalAlignment = Alignment.Bottom) {
        DepTime(f, 15.sp)
        Text(" → ", style = style(W.Tertiary, 11.sp))
        ArrTime(f, 15.sp)
    }
    Text(f.situation(now), style = style(W.Secondary, 10.sp), maxLines = 1)
}

@Composable
private fun Medium(f: Flight, now: Instant, modifier: GlanceModifier = GlanceModifier.fillMaxSize()) {
    val ctx = LocalContext.current
    Column(modifier) {
        Header(f, showAirline = true)
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(f.origin.code, style = style(W.Primary, 22.sp, bold = true))
            Image(ImageProvider(routeBitmap(ctx, 150, f, now)), null, GlanceModifier.defaultWeight().height(16.dp).padding(horizontal = 6.dp), contentScale = ContentScale.Fit)
            Text(f.destination.code, style = style(W.Primary, 22.sp, bold = true))
        }
        Row(GlanceModifier.fillMaxWidth()) {
            Text(listOfNotNull(f.origin.displayName, f.origin.terminal).joinToString(" "), style = style(W.Secondary, 10.sp), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            Text(middleInfo(f, now), style = style(W.Tertiary, 10.sp), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            Text(listOfNotNull(f.destination.displayName, f.destination.terminal).joinToString(" "), style = style(W.Secondary, 10.sp), maxLines = 1)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            DepTime(f, 18.sp)
            Spacer(GlanceModifier.defaultWeight())
            Text(f.situation(now), style = style(W.Secondary, 10.sp), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            ArrTime(f, 18.sp)
        }
    }
}

/** 航线下方的中间信息：飞行中显示进度；否则显示时长（+ 时差） */
private fun middleInfo(f: Flight, now: Instant): String {
    if (f.phase == Phase.DEPARTED) return "已飞 ${(f.progress(now) * 100).toInt()}%"
    val dur = TimeFmt.duration(f.departure.plannedAt ?: f.departure.best, f.arrival.plannedAt ?: f.arrival.best)
    val diff = TimeFmt.zoneDiff(f)
    return listOfNotNull(dur, diff).joinToString(" · ")
}

@Composable
private fun Others(list: List<Watched>, now: Instant, maxRows: Int) {
    if (list.isEmpty() || maxRows <= 0) return
    Spacer(GlanceModifier.height(6.dp))
    Row(GlanceModifier.fillMaxWidth()) {
        Text("其他关注航班", style = style(W.Tertiary, 10.sp))
        Spacer(GlanceModifier.defaultWeight())
        Text("共 ${list.size + 1} 班", style = style(W.Tertiary, 10.sp))
    }
    Spacer(GlanceModifier.height(4.dp))
    list.take(maxRows).forEach { w ->
        val f = w.flight
        Row(
            GlanceModifier.fillMaxWidth().height(40.dp).background(c(W.RowGlass)).cornerRadius(10.dp).padding(horizontal = 8.dp)
                .clickable(actionStartActivity<MainActivity>(actionParametersOf(FLIGHT_ID to f.key))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(ImageProvider(sceneRes(f, now)), null, GlanceModifier.size(26.dp).cornerRadius(6.dp), contentScale = ContentScale.Crop)
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.flightNo, style = style(W.Primary, 12.sp, bold = true, strike = f.phase == Phase.CANCELLED))
                    Spacer(GlanceModifier.width(4.dp))
                    Chip(f.routeKind.label, W.Primary, W.categoryBg(f.routeKind))
                }
                Row {
                    Text("${f.origin.code} → ${f.destination.code} · ", style = style(W.Secondary, 10.sp))
                    Text(f.phase.label, style = style(W.statusFg(f.phase), 10.sp))
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val delayed = f.isDelayedShown
                Text(TimeFmt.hm(f.departure.best, f.origin.zone), style = style(if (delayed) W.DelayHighlight else W.Primary, 13.sp, bold = true))
                val sub = if (delayed) TimeFmt.delayText(f.departure.delayMinutes) else f.boardingGate?.let { "登机口 $it" }
                if (sub != null) Text(sub, style = style(if (delayed) W.DelayHighlight else W.Tertiary, 9.sp))
            }
        }
        Spacer(GlanceModifier.height(4.dp))
    }
}

// ───────────────────────── 航线条位图 ─────────────────────────

/**
 * Glance 不能任意摆放元素，所以把"起点圆点 — 已飞实线 — 飞机 — 未飞虚线 — 终点圆点"画成一张小图。
 * 未起飞时飞机停在起点附近；飞行中按进度定位；到达后停在终点。
 */
private fun routeBitmap(ctx: Context, widthDp: Int, f: Flight, now: Instant): Bitmap {
    val d = ctx.resources.displayMetrics.density
    val w = (widthDp * d).toInt().coerceAtLeast(40)
    val h = (16 * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val cv = Canvas(bmp)
    val cy = h / 2f
    val r = 2.5f * d
    val progress = when (f.phase) {
        Phase.DEPARTED -> f.progress(now).toFloat()
        Phase.ARRIVED -> 1f
        else -> 0.12f
    }
    val start = r
    val end = w - r
    val px = start + (end - start) * progress
    val flown = f.phase == Phase.DEPARTED || f.phase == Phase.ARRIVED
    val green = android.graphics.Color.argb(230, 52, 211, 153)
    val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (flown) green else android.graphics.Color.argb(200, 255, 255, 255); strokeWidth = 1.5f * d
    }
    val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(120, 255, 255, 255); strokeWidth = 1.2f * d
        pathEffect = DashPathEffect(floatArrayOf(4 * d, 3 * d), 0f)
    }
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (flown) green else android.graphics.Color.WHITE }
    cv.drawLine(start, cy, px, cy, solid)
    cv.drawLine(px, cy, end, cy, dashed)
    cv.drawCircle(start, cy, r, dot)
    cv.drawCircle(end, cy, r, Paint(dot).apply { color = if (f.phase == Phase.ARRIVED) green else android.graphics.Color.WHITE })

    // 飞机：Material "flight" 图形（机头朝上），转 90° 朝右
    if (f.phase != Phase.CANCELLED) {
        val plane = PathParser.createPathFromPathData(PLANE_PATH)
        val s = (h * 0.95f) / 24f
        val m = Matrix().apply {
            postTranslate(-12f, -12f)
            postRotate(90f)
            postScale(s, s)
            postTranslate(px.coerceIn(h / 2f, w - h / 2f), cy)
        }
        plane.transform(m)
        cv.drawPath(plane, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    }
    return bmp
}

private const val PLANE_PATH =
    "M21,16v-2l-8,-5V3.5C13,2.67 12.33,2 11.5,2S10,2.67 10,3.5V9l-8,5v2l8,-2.5V19l-2,1.5V22l3.5,-1 3.5,1v-1.5L13,19v-5.5L21,16z"

val FLIGHT_ID = androidx.glance.action.ActionParameters.Key<String>(MainActivity.EXTRA_FLIGHT_ID)

/** 飞常准给的是公司全称（"中国东方航空股份有限公司"），小组件只放得下简称 */
internal fun shortAirline(name: String?): String? {
    if (name.isNullOrBlank()) return null
    var n = name.trim()
    for (suffix in listOf("股份有限公司", "有限责任公司", "有限公司", "集团")) n = n.removeSuffix(suffix)
    return when (n) {
        "中国国际航空" -> "中国国航"
        "中国东方航空" -> "东方航空"
        "中国南方航空" -> "南方航空"
        else -> n
    }
}

/** 航司二字码 → (航司小图标, 联盟小图标) */
private val LocalBrands = staticCompositionLocalOf<Map<String, Pair<android.graphics.Bitmap?, android.graphics.Bitmap?>>> { emptyMap() }
