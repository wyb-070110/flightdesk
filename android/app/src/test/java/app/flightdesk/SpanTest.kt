package app.flightdesk

import app.flightdesk.util.TimeFmt
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

class SpanTest {
    @Test fun spanFormats() {
        assertEquals("46 天 9 小时", TimeFmt.span(Duration.ofMinutes(1113L * 60 + 42)))
        assertEquals("25 小时 0 分钟", TimeFmt.span(Duration.ofHours(25)))
        assertEquals("1 小时 17 分钟", TimeFmt.span(Duration.ofMinutes(77)))
        assertEquals("59 分钟", TimeFmt.span(Duration.ofMinutes(59)))
    }
}
