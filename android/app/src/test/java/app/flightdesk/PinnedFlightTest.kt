package app.flightdesk

import app.flightdesk.data.AirportRef
import app.flightdesk.data.Flight
import app.flightdesk.data.FlightExtra
import app.flightdesk.data.Phase
import app.flightdesk.data.Times
import app.flightdesk.data.Watched
import app.flightdesk.push.PinnedFlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

class PinnedFlightTest {
    private val now = Instant.parse("2026-11-29T00:00:00Z")   // 北京时间 08:00
    private fun at(min: Long) = now.plus(Duration.ofMinutes(min)).toString()

    private fun flight(no: String, depMin: Long, phase: Phase = Phase.SCHEDULED, gate: String? = null, extra: FlightExtra? = null) = Watched(
        Flight(
            flightNo = no, date = "2026-11-29",
            origin = AirportRef("PEK", city = "北京", terminal = "T2", timeZoneID = "Asia/Shanghai"),
            destination = AirportRef("SHA", city = "上海", timeZoneID = "Asia/Shanghai"),
            departure = Times(planned = at(depMin)), arrival = Times(planned = at(depMin + 120)),
            phase = phase, checkInCounters = "H12-H22", boardingGate = gate, extra = extra,
        ),
    )

    @Test fun picksEarliestWithinTwoHours() {
        val list = listOf(flight("MU2", 100), flight("MU1", 60), flight("MU3", 200))
        assertEquals("MU1", PinnedFlight.pick(list, now)?.flightNo)
        assertNull(PinnedFlight.pick(listOf(flight("MU3", 150)), now))                         // 2.5 小时后：还不显示
        assertNull(PinnedFlight.pick(listOf(flight("MU1", 30, Phase.DEPARTED)), now))           // 已起飞：收起
        assertEquals("MU1", PinnedFlight.pick(listOf(flight("MU1", -20, Phase.DELAYED)), now)?.flightNo) // 过点没起飞（延误）：继续显示
    }

    @Test fun contentLines() {
        val e = FlightExtra(premiumCheckIn = "H19-H22", entrance = "8-12号门", checkInClose = at(30), boardingStart = at(60))
        val c = PinnedFlight.content(flight("MU5104", 100, gate = "32", extra = e).flight)
        assertEquals("MU5104 · 09:40 起飞", c.title)
        assertEquals("值机 H12-H22 · 入口 8-12号门 · 登机口 32", c.summary)
        assertEquals(
            listOf("值机柜台 H12-H22 · 头等/公务 H19-H22", "建议入口 8-12号门", "登机口 32", "值机截止 08:30 · 开始登机 09:00", "北京 T2 → 上海"),
            c.lines,
        )
        assertEquals("登机口待公布", PinnedFlight.content(flight("MU1", 60).flight).lines[1])
    }
}
