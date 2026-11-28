package app.flightdesk.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.flightdesk.data.AirlineBrands

/**
 * 航司名后面的小标志 + 所属联盟（白色圆角底，深色背景上也清楚）。
 * 没有标志 / 不属于联盟时对应部分不显示；第一次需要联网下载，之后用本地缓存。
 */
@Composable
fun AirlineBadge(flightNo: String, showAllianceName: Boolean = false, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }

    data class Brand(val logo: Bitmap?, val alliance: Bitmap?, val allianceName: String?)
    val brand by produceState<Brand?>(null, flightNo, px) {
        val logo = AirlineBrands.airlineIcon(context, flightNo, px)
        val alliance = AirlineBrands.alliance(context, flightNo)
        value = Brand(logo, alliance?.let { AirlineBrands.allianceIcon(context, it.first, px) }, alliance?.second?.zh)
    }
    val b = brand ?: return
    if (b.logo == null && b.allianceName == null) return

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        b.logo?.let { Image(it.asImageBitmap(), contentDescription = "航司标志", modifier = Modifier.size(size)) }
        b.alliance?.let { Image(it.asImageBitmap(), contentDescription = b.allianceName, modifier = Modifier.size(size)) }
        if (showAllianceName && b.allianceName != null) {
            Text(b.allianceName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
