package app.flightdesk.sms

import java.time.LocalDate

/**
 * 出票 / 行程短信 → 航班号 + 日期（+ 起降机场）。纯规则，不用 AI，短信原文不出手机。
 * 规则和 Gmail 导入脚本（gmail-import/Code.gs）一致：航班号附近最近的日期；起降地优先认三字码，
 * 其次认"大同-武汉""大同(云冈机场)至武汉"这类中文城市（用内置机场库的中文名），能唯一对应机场时才填三字码。
 */
object SmsParser {
    data class Found(
        val flightNo: String,
        val date: String,
        val dep: String? = null,
        val arr: String? = null,
        /** 给待确认列表看的一行：发件方 · 起降城市 · 时刻 */
        val summary: String,
    )

    /** 与 Gmail 脚本相同的航司二字码白名单（国内各航司 + 港澳台 + 常见国际航司），避免把订单号、车次之类当成航班 */
    private val AIRLINES = (
        "CA MU CZ HU 3U ZH MF FM SC KN GS 9C HO JD G5 8L EU PN TV GJ DZ BK NS QW KY GX A6 DR UQ RY JR LT CN " +
        "AQ 9H GT OQ FU GY YI Y8 CX UO HX NX CI BR AE IT B7 JX NH JL MM GK BC IJ 7G KE OZ 7C LJ TW BX ZE RS " +
        "RF SQ TR 3K MI TG FD WE SL DD VZ VN VJ QH PR 5J Z2 MH AK D7 OD GA QZ JT ID BI AI 6E UK UL NZ QF JQ " +
        "VA FJ EK QR EY SV WY GF KU ET MS UA AA DL AS B6 WN HA AC WS BA VS LH LX OS AF KL TK SU AY SK LO IB " +
        "AZ EI TP SN"
        ).split(' ').toSet()

    /** 至少要有一个和航班相关的词，验证码、快递之类直接跳过 */
    private val KEYWORDS = Regex("航班|机票|出票|值机|登机|起飞|乘机|行程|客票|改签|延误|取消|备降|flight|boarding", RegexOption.IGNORE_CASE)

    private val FLIGHT = Regex("""(?:^|[^A-Za-z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\s?(\d{2,4})(?![0-9A-Za-z])""")
    private val DATE_FULL = Regex("""(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})""")
    private val DATE_CN = Regex("""(?:^|[^\d年])(\d{1,2})月(\d{1,2})[日号]""")
    private val CODE_PAIR = Regex("""\b([A-Z]{3})\b\s*(?:-|–|—|→|->|>|至|到|飞往)\s*\b([A-Z]{3})\b""")
    private val CITY_PAIR = Regex("""([一-龥]{2,8})(?:\s*[(（][^)）]{0,16}[)）])?\s*(?:-|–|—|→|->|至|到|飞往|飞)\s*([一-龥]{2,8})""")
    private val TIME = Regex("""(?<!\d)([01]?\d|2[0-3])[:：]([0-5]\d)(?!\d)""")
    private val SIGNATURE = Regex("""[【\[]([^】\]]{2,12})[】\]]""")

    /**
     * @param received 收到短信的日期（用来补年份：没写年份且比收到日早 60 天以上 → 算明年）
     * @param cities 中文城市名查询（见 [Cities]）
     */
    fun parse(body: String, sender: String?, received: LocalDate, cities: Cities = Cities.NONE): List<Found> {
        val text = normalize(body)
        if (!KEYWORDS.containsMatchIn(text)) return emptyList()
        val dates = findDates(text, received)
        if (dates.isEmpty()) return emptyList()
        val from = SIGNATURE.find(text)?.groupValues?.get(1)?.trim() ?: sender?.takeIf { it.isNotBlank() }

        val out = LinkedHashMap<String, Found>()
        for (m in FLIGHT.findAll(text)) {
            val code = m.groupValues[1]
            if (code !in AIRLINES) continue
            val pos = m.range.first + m.value.indexOf(code)
            val date = dates.minByOrNull { kotlin.math.abs(it.first - pos) }
                ?.takeIf { kotlin.math.abs(it.first - pos) <= 120 }?.second ?: continue
            val flightNo = code + m.groupValues[2].toInt()

            // 起降地：先在航班号后面找（往返行程不会抓到上一段），找不到再连前面一起找
            val after = text.substring(pos, (pos + 80).coerceAtMost(text.length))
            val around = text.substring((pos - 60).coerceAtLeast(0), (pos + 80).coerceAtMost(text.length))
            var dep: String? = null
            var arr: String? = null
            var route: String? = null
            for (win in listOf(after, around)) {
                CODE_PAIR.find(win)?.takeIf { it.groupValues[1] != it.groupValues[2] }?.let {
                    dep = it.groupValues[1]; arr = it.groupValues[2]; route = "${it.groupValues[1]}→${it.groupValues[2]}"
                }
                if (route == null) for (c in CITY_PAIR.findAll(win)) {
                    val a = trimLeft(c.groupValues[1], cities::known) ?: continue
                    val b = trimRight(c.groupValues[2], cities::known) ?: continue
                    if (a == b) continue
                    route = "$a→$b"
                    dep = cities.code(a); arr = cities.code(b)
                    break
                }
                if (route != null) break
            }
            val time = TIME.find(text, m.range.last.coerceAtMost(text.length - 1))
                ?.takeIf { it.range.first - m.range.last <= 60 }
                ?.let { "${it.groupValues[1].padStart(2, '0')}:${it.groupValues[2]}" }
            val summary = listOfNotNull("短信", from, route, time)
                .joinToString(" · ")
            out.putIfAbsent("${flightNo}_$date", Found(flightNo, date, dep, arr, summary))
        }
        return out.values.toList()
    }

    /** 全角字母数字、冒号、横线 → 半角；去掉零宽字符 */
    private fun normalize(s: String): String = buildString(s.length) {
        for (ch in s) append(
            when (ch) {
                in '！'..'～' -> if (ch == '（' || ch == '）' || ch == '：') ch else (ch.code - 0xFEE0).toChar()
                '　', ' ' -> ' '
                '​', '‌', '‍', '﻿' -> continue
                else -> ch
            },
        )
    }

    private fun findDates(text: String, received: LocalDate): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        fun add(pos: Int, y: Int, mo: Int, d: Int, hasYear: Boolean) {
            var date = runCatching { LocalDate.of(y, mo, d) }.getOrNull() ?: return
            if (!hasYear && date.isBefore(received.minusDays(60))) date = date.plusYears(1)
            out += pos to date.toString()
        }
        DATE_FULL.findAll(text).forEach { add(it.range.first, it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt(), true) }
        DATE_CN.findAll(text).forEach {
            add(it.range.first + it.value.indexOf(it.groupValues[1] + "月"), received.year, it.groupValues[1].toInt(), it.groupValues[2].toInt(), false)
        }
        return out
    }

    /** "成功购买大同" → "大同"：取结尾处最长的、内置机场库认识的名字 */
    private fun trimLeft(s: String, isCity: (String) -> Boolean): String? =
        (minOf(s.length, 8) downTo 2).map { s.takeLast(it) }.firstOrNull(isCity)

    /** "武汉天河机场" → "武汉天河"：取开头处最长的、内置机场库认识的名字 */
    private fun trimRight(s: String, isCity: (String) -> Boolean): String? =
        (minOf(s.length, 8) downTo 2).map { s.take(it) }.firstOrNull(isCity)
}
