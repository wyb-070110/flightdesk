package app.flightdesk

import app.flightdesk.widget.shortAirline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetTextTest {
    @Test fun airlineShortNames() {
        assertEquals("东方航空", shortAirline("中国东方航空股份有限公司"))
        assertEquals("中国国航", shortAirline("中国国际航空股份有限公司"))
        assertEquals("南方航空", shortAirline("中国南方航空股份有限公司"))
        assertEquals("海南航空控股", shortAirline("海南航空控股股份有限公司"))
        assertEquals("新西兰航空", shortAirline("新西兰航空"))
        assertNull(shortAirline(" "))
    }
}
