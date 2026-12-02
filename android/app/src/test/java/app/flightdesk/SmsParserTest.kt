package app.flightdesk

import app.flightdesk.sms.Cities
import app.flightdesk.sms.SmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 短信样例都是按航司 / 平台常见格式编的，不含真实姓名、票号 */
class SmsParserTest {
    private val received = LocalDate.of(2026, 12, 2)
    /** 名字和内置 assets/airports.json 一致 */
    private val cities = Cities(
        mapOf(
            "DAT" to "大同云冈", "WUH" to "武汉天河", "PEK" to "北京首都", "PKX" to "北京大兴", "CAN" to "广州白云",
            "SZX" to "深圳宝安", "HRB" to "哈尔滨太平", "URC" to "乌鲁木齐地窝堡", "NYC" to "New York",
        ),
    )

    private fun parse(s: String, sender: String? = "10690000") = SmsParser.parse(s, sender, received, cities)

    @Test fun airlineTicket() {
        val r = parse("【东方航空】尊敬的旅客，您已成功购买2027年01月14日 MU6734 大同-武汉 航班，12:45起飞，请提前办理值机。")
        assertEquals(1, r.size)
        with(r[0]) {
            assertEquals("MU6734", flightNo)
            assertEquals("2027-01-14", date)
            assertEquals("DAT", dep)
            assertEquals("WUH", arr)
            assertEquals("短信 · 东方航空 · 大同→武汉 · 12:45", summary)
        }
    }

    @Test fun travelAgencyWithAirportsInBrackets() {
        val r = parse("【携程旅行】您预订的01月14日 东航MU6734 大同(云冈机场)-武汉(天河机场T3) 12:45-14:55 的机票已出票，祝您旅途愉快。")
        assertEquals("MU6734", r.single().flightNo)
        assertEquals("2027-01-14", r[0].date)              // 没写年份、早于收到日期 60 天以上 → 明年
        assertEquals("DAT", r[0].dep)
        assertEquals("短信 · 携程旅行 · 大同→武汉 · 12:45", r[0].summary)
    }

    @Test fun multiAirportCityGivesNoCode() {
        val r = parse("【海南航空】您好，您购买的12月20日HU7715北京至深圳航班已出票，起飞时间 18:30。")
        with(r.single()) {
            assertEquals("HU7715", flightNo)
            assertEquals("2026-12-20", date)
            assertNull(dep)                                   // 北京有两个机场，交给云端按航班号查
            assertEquals("SZX", arr)
            assertTrue(summary.contains("北京→深圳"))
        }
    }

    @Test fun roundTripAndFullWidth() {
        val r = parse("【南方航空】往返行程：去程 ２０２７年２月２６日 ＣＺ３１０１ 广州-北京；返程 2027年3月2日 CZ3102 北京-广州，请留意值机时间。")
        assertEquals(listOf("CZ3101" to "2027-02-26", "CZ3102" to "2027-03-02"), r.map { it.flightNo to it.date })
        assertEquals("CAN", r[0].dep)
        assertTrue(r[1].summary.contains("北京→广州"))          // 返程不会抓到去程的城市
    }

    @Test fun codesAndEnglish() {
        val r = parse("Your flight NZ 289 PVG-AKL on 2027-02-26 is confirmed. Boarding 18:40.", sender = "Air NZ")
        with(r.single()) {
            assertEquals("NZ289", flightNo)
            assertEquals("PVG", dep)
            assertEquals("AKL", arr)
            assertEquals("短信 · Air NZ · PVG→AKL · 18:40", summary)
        }
    }

    @Test fun cityNamesFromBuiltInAirports() {
        val r = parse("【南方航空】您已购买12月25日CZ6902乌鲁木齐至哈尔滨的航班，10:05起飞。")
        with(r.single()) {
            assertEquals("URC", dep)
            assertEquals("HRB", arr)
            assertTrue(summary.contains("乌鲁木齐→哈尔滨"))
        }
        // 内置库没有中文名的城市：不显示起降，航班号和日期照样识别
        val u = parse("【国航】您已购买12月25日CA1234北京至延吉航班。")
        assertEquals("CA1234", u.single().flightNo)
        assertNull(u.single().arr)
    }

    @Test fun smallerChineseAirlines() {
        // 九元航空 AQ、长安航空 9H、重庆航空 OQ 等也在名单里
        val r = parse("【携程旅行】您预订的2月22日 九元航空AQ1051 广州-大同 06:20起飞的机票已出票。")
        assertEquals("AQ1051", r.single().flightNo)
        assertEquals("2027-02-22", r[0].date)
        assertEquals("DAT", r[0].arr)
    }

    @Test fun ignoresUnrelated() {
        assertTrue(parse("【某银行】您尾号1234的卡于12月01日消费CA88元。").isEmpty())                 // 没有航班相关的词
        assertTrue(parse("【顺丰】您的快递 SF1234 已于12月1日签收").isEmpty())
        assertTrue(parse("您的验证码是 123456，用于登机牌查询。").isEmpty())                           // 没日期、没航班号
        assertTrue(parse("【12306】您购买的12月5日G1234次列车已出票，行程愉快").isEmpty())              // G1 不是航司
    }
}
