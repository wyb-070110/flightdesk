package app.flightdesk.ui

import android.graphics.Color as AColor
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.flightdesk.R
import app.flightdesk.data.Airports
import app.flightdesk.data.Flight
import app.flightdesk.data.TrackPoint
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 航班地图（OpenStreetMap，免费、不需要 key）：
 * 灰色虚线 = 两机场之间的大圆航线；蓝色实线 = 云端记录的实际轨迹；飞机图标 = 最新位置，按航向旋转。
 */
@Composable
fun FlightMap(flight: Flight, track: List<TrackPoint>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            isTilesScaledToDpi = true
        }
    }
    DisposableEffect(Unit) {
        mapView.onResume()
        onDispose { mapView.onPause(); mapView.onDetach() }
    }

    AndroidView(
        modifier = modifier,
        factory = { mapView },
        update = { map ->
            map.overlays.clear()
            val points = mutableListOf<GeoPoint>()
            val a = flight.origin.coordinate?.let { GeoPoint(it.first, it.second) }
            val b = flight.destination.coordinate?.let { GeoPoint(it.first, it.second) }

            if (a != null && b != null) {
                val route = greatCircle(a, b, 64)
                map.overlays.add(Polyline(map).apply {
                    setPoints(route)
                    outlinePaint.apply {
                        color = AColor.argb(170, 200, 210, 230)
                        strokeWidth = 5f
                        pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f, 14f), 0f)
                        strokeCap = Paint.Cap.ROUND
                    }
                })
                points += route
            }
            if (track.size >= 2) {
                val tp = track.map { GeoPoint(it.latitude, it.longitude) }
                map.overlays.add(Polyline(map).apply {
                    setPoints(tp)
                    outlinePaint.apply { color = AColor.parseColor("#4C9BFF"); strokeWidth = 8f; strokeCap = Paint.Cap.ROUND }
                })
                points += tp
            }
            listOfNotNull(a?.let { it to flight.origin.code }, b?.let { it to flight.destination.code }).forEach { (p, code) ->
                map.overlays.add(Marker(map).apply {
                    position = p
                    title = code
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                })
            }
            flight.position?.let { pos ->
                val p = GeoPoint(pos.latitude, pos.longitude)
                map.overlays.add(Marker(map).apply {
                    position = p
                    title = flight.flightNo
                    icon = ContextCompat.getDrawable(map.context, R.drawable.ic_plane)
                    // ic_plane 机头朝上（正北），航向即旋转角；osmdroid 的 rotation 是逆时针
                    rotation = -(pos.heading ?: 0.0).toFloat()
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    isFlat = true
                })
                points += p
            }

            if (points.size >= 2) {
                // 地图还没排版完时缩放会算错（起点被挤出画面），等有了宽高再框住全部点
                val box = BoundingBox.fromGeoPointsSafe(points).increaseByScale(1.4f)
                val fit = { runCatching { map.zoomToBoundingBox(box, false, (40 * map.resources.displayMetrics.density).toInt()) } }
                if (map.width > 0 && map.height > 0) map.post { fit() }
                else map.addOnFirstLayoutListener { _, _, _, _, _ -> fit() }
            } else if (points.size == 1) {
                map.controller.setZoom(6.0)
                map.controller.setCenter(points[0])
            }
            map.invalidate()
        },
    )
}

/** 大圆航线上均匀取 n 个点 */
fun greatCircle(a: GeoPoint, b: GeoPoint, n: Int): List<GeoPoint> {
    val r = Math.PI / 180
    val p1 = a.latitude * r; val l1 = a.longitude * r
    val p2 = b.latitude * r; val l2 = b.longitude * r
    val d = 2 * asin(sqrt(sin((p2 - p1) / 2).pow(2) + cos(p1) * cos(p2) * sin((l2 - l1) / 2).pow(2)))
    if (d < 1e-9) return listOf(a, b)
    return (0 until n).map { i ->
        val f = i.toDouble() / (n - 1)
        val aa = sin((1 - f) * d) / sin(d)
        val bb = sin(f * d) / sin(d)
        val x = aa * cos(p1) * cos(l1) + bb * cos(p2) * cos(l2)
        val y = aa * cos(p1) * sin(l1) + bb * cos(p2) * sin(l2)
        val z = aa * sin(p1) + bb * sin(p2)
        GeoPoint(atan2(z, sqrt(x * x + y * y)) / r, atan2(y, x) / r)
    }
}
