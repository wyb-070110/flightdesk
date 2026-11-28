package app.flightdesk

import app.flightdesk.data.CloudApi
import app.flightdesk.data.Phase
import app.flightdesk.data.RouteKind
import app.flightdesk.data.Watched
import app.flightdesk.util.TimeFmt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ModelsTest {
    /** 与云端 GET /api/flights 实际返回的一条记录同结构（本地 wrangler dev 测试时抓的） */
    private val sample = """
    {"flight":{"flightNo":"NZ288","date":"2026-11-28","airline":"新西兰航空","aircraftType":"789",
      "origin":{"code":"PVG","name":"上海浦东","city":"上海","terminal":"T1","timeZoneID":"Asia/Shanghai"},
      "destination":{"code":"AKL","name":"奥克兰","city":"奥克兰","terminal":"I","timeZoneID":"Pacific/Auckland"},
      "departure":{"planned":"2026-11-28T14:40:00Z","estimated":"2026-11-28T15:15:00Z"},
      "arrival":{"planned":"2026-11-29T02:10:00Z","estimated":"2026-11-29T02:35:00Z"},
      "phase":"delayed","statusText":"延误","checkInCounters":"G01-G10","onTimeRate":"78%",
      "shareCodes":["MU779"],"lastUpdated":"2026-11-28T11:30:55Z","isDemo":false,
      "raw":{"FlightNo":"NZ288"},"id":"NZ288-2026-11-28-PVG","futureField":123},
     "track":[],"addedAt":"2026-11-28T11:30:00Z"}
    """.trimIndent()

    @Test fun decodesCloudJson() {
        val w = CloudApi.JSON.decodeFromString(Watched.serializer(), sample)
        assertEquals("NZ288-2026-11-28-PVG", w.id)
        assertEquals(Phase.DELAYED, w.flight.phase)
        assertEquals(35, w.flight.departure.delayMinutes)
        assertEquals(listOf("MU779"), w.flight.shareCodes)
        assertNull(w.flight.boardingGate)
        // 22:40 上海出发 → 次日 15:35 奥克兰到达（+1）
        val f = w.flight
        assertEquals("23:15", TimeFmt.hm(f.departure.best, f.origin.zone))
        assertEquals("15:35 +1", TimeFmt.hm(f.arrival.best, f.destination.zone, f.departure.plannedAt, f.origin.zone))
        assertEquals("+5h", TimeFmt.zoneDiff(f, Instant.parse("2026-11-28T14:40:00Z")))
    }

    @Test fun routeKinds() {
        assertEquals(RouteKind.DOMESTIC, RouteKind.of("SHA", "PEK"))
        assertEquals(RouteKind.DOMESTIC, RouteKind.of("AKL", "ZQN"))
        assertEquals(RouteKind.REGIONAL, RouteKind.of("PVG", "HKG"))
        assertEquals(RouteKind.INTERNATIONAL, RouteKind.of("PVG", "NRT"))
        assertEquals(RouteKind.INTERCONTINENTAL, RouteKind.of("PVG", "AKL"))
        assertEquals(RouteKind.INTERCONTINENTAL, RouteKind.of("PEK", "LHR"))
    }

    @Test fun encodeRoundTrip() {
        val w = CloudApi.JSON.decodeFromString(Watched.serializer(), sample)
        val again = CloudApi.JSON.decodeFromString(Watched.serializer(), CloudApi.JSON.encodeToString(Watched.serializer(), w))
        assertEquals(w, again)
    }

    @Test fun decodesExtra() {
        val json = """{"flight":{"flightNo":"MU5101","date":"2026-11-29","origin":{"code":"XYZ","latitude":31.19779,"longitude":121.33347},
          "destination":{"code":"PEK"},"departure":{"planned":"2026-11-29T00:00:00Z"},"arrival":{},"phase":"scheduled",
          "extra":{"checkInClose":"2026-11-28T23:30:00Z","distanceKm":1178,"aircraftAgeYears":0.5,"entrance":"6、7号门",
            "departureWeather":{"summary":"晴","tempHigh":"16","tempLow":"10"}}}}"""
        val w = CloudApi.JSON.decodeFromString(Watched.serializer(), json)
        val e = w.flight.extra!!
        assertEquals(1178.0, e.distanceKm!!, 0.0)
        assertEquals("6、7号门", e.entrance)
        assertEquals("晴 10~16°C", e.departureWeather!!.text)
        assertEquals("07:30", TimeFmt.hm(app.flightdesk.data.parseInstant(e.checkInClose!!), w.flight.origin.zone))
        // 内置机场表里没有 XYZ，坐标用数据源给的
        assertEquals(31.19779 to 121.33347, w.flight.origin.coordinate)
    }
}
