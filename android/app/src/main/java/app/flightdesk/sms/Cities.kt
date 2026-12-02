package app.flightdesk.sms

/**
 * 短信里的中文城市名 → 机场三字码，只用 app 内置的机场库（assets/airports.json：mwgg/Airports + 中文名覆盖）。
 * - 城市名是某个中文机场名的开头就算认识：大同 → 大同云冈 DAT，哈尔滨 → 哈尔滨太平 HRB
 * - 也认完整机场名：武汉天河 → WUH
 * - 对应多个机场（北京 → 首都 / 大兴）只认城市，不给三字码，交给云端按航班号查
 * 内置库里没有中文名的机场认不出来，这时只是不显示起降城市，航班号和日期照样识别。
 */
class Cities(airportNames: Map<String, String>) {
    private val names: Map<String, String> = airportNames.filterValues { CJK.containsMatchIn(it) }

    fun known(name: String): Boolean = name.length >= 2 && names.values.any { it.startsWith(name) }

    fun code(name: String): String? = names.filterValues { it.startsWith(name) }.keys.singleOrNull()

    companion object {
        val NONE = Cities(emptyMap())
        private val CJK = Regex("[\\u4e00-\\u9fff]")
    }
}
