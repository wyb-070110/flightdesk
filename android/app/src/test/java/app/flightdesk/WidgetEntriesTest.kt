package app.flightdesk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** 小组件列表里要有小 / 中 / 大三个入口，且中号沿用旧类名（桌面上已有的不失效） */
class WidgetEntriesTest {
    private val main = File("src/main")
    private val ns = "http://schemas.android.com/apk/res/android"

    private fun doc(f: File) = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(f)

    @Test fun manifestHasThreeWidgetReceivers() {
        val receivers = doc(File(main, "AndroidManifest.xml")).getElementsByTagName("receiver")
        // 只看小组件（带 appwidget meta-data 的），短信等其他 receiver 不算
        val map = (0 until receivers.length).mapNotNull { i ->
            val r = receivers.item(i) as org.w3c.dom.Element
            val meta = r.getElementsByTagName("meta-data").item(0) as? org.w3c.dom.Element ?: return@mapNotNull null
            r.getAttributeNS(ns, "name") to meta.getAttributeNS(ns, "resource")
        }.toMap()
        assertEquals(
            mapOf(
                ".widget.FlightWidgetSmallReceiver" to "@xml/flight_widget_small_info",
                ".widget.FlightWidgetReceiver" to "@xml/flight_widget_info",
                ".widget.FlightWidgetLargeReceiver" to "@xml/flight_widget_large_info",
            ),
            map,
        )
    }

    @Test fun providersHaveDistinctDefaultSizesAndAreResizable() {
        val cells = listOf("flight_widget_small_info" to (2 to 2), "flight_widget_info" to (4 to 2), "flight_widget_large_info" to (4 to 4))
        for ((name, wh) in cells) {
            val p = doc(File(main, "res/xml/$name.xml")).documentElement
            assertEquals(name, wh.first.toString(), p.getAttributeNS(ns, "targetCellWidth"))
            assertEquals(name, wh.second.toString(), p.getAttributeNS(ns, "targetCellHeight"))
            assertEquals(name, "horizontal|vertical", p.getAttributeNS(ns, "resizeMode"))
            assertTrue(name, p.getAttributeNS(ns, "previewLayout").startsWith("@layout/widget_preview_"))
            assertTrue(name, File(main, "res/layout/${p.getAttributeNS(ns, "previewLayout").removePrefix("@layout/")}.xml").exists())
        }
    }
}
