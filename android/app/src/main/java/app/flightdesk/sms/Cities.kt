package app.flightdesk.sms

/**
 * 短信里的中文城市名 → 机场三字码。
 * - 常用城市表优先（和云端 places.ts 一致，多机场城市如北京、上海只认城市不给三字码）
 * - 表里没有的，用机场库的中文机场名兜底：两个字的城市名是某个机场名的开头（大同 → 大同云冈 DAT），
 *   且只对应一个机场时给三字码
 */
class Cities(private val airportNames: Map<String, String>) {
    fun known(name: String): Boolean =
        name in SINGLE || name in MULTI || (name.length == 2 && airportNames.values.any { it.startsWith(name) })

    fun code(name: String): String? {
        SINGLE[name]?.let { return it }
        if (name in MULTI) return null
        val hits = airportNames.filterValues { it.startsWith(name) }.keys
        return hits.singleOrNull()
    }

    companion object {
        val NONE = Cities(emptyMap())

        /** 多机场城市：只认城市名，不给三字码（交给云端按航班号自己查） */
        private val MULTI = setOf("北京", "上海", "成都", "台北", "东京", "大阪", "首尔", "曼谷", "伦敦", "巴黎", "纽约", "伊斯坦布尔", "莫斯科", "米兰", "罗马")

        private val SINGLE = mapOf(
            "广州" to "CAN", "深圳" to "SZX", "重庆" to "CKG", "昆明" to "KMG", "西安" to "XIY", "杭州" to "HGH", "南京" to "NKG",
            "武汉" to "WUH", "长沙" to "CSX", "厦门" to "XMN", "福州" to "FOC", "青岛" to "TAO", "天津" to "TSN", "沈阳" to "SHE",
            "大连" to "DLC", "哈尔滨" to "HRB", "郑州" to "CGO", "三亚" to "SYX", "海口" to "HAK", "乌鲁木齐" to "URC", "兰州" to "LHW",
            "南宁" to "NNG", "贵阳" to "KWE", "拉萨" to "LXA", "大同" to "DAT", "太原" to "TYN", "济南" to "TNA", "合肥" to "HFE",
            "南昌" to "KHN", "石家庄" to "SJW", "呼和浩特" to "HET", "长春" to "CGQ", "银川" to "INC", "西宁" to "XNN", "宁波" to "NGB",
            "温州" to "WNZ", "无锡" to "WUX", "珠海" to "ZUH", "桂林" to "KWL", "丽江" to "LJG", "西双版纳" to "JHG", "张家界" to "DYG",
            "烟台" to "YNT", "泉州" to "JJN", "秦皇岛" to "BPE", "鄂尔多斯" to "DSN", "包头" to "BAV", "大理" to "DLU",
            "香港" to "HKG", "澳门" to "MFM", "新加坡" to "SIN", "吉隆坡" to "KUL", "迪拜" to "DXB", "多哈" to "DOH",
            "奥克兰" to "AKL", "基督城" to "CHC", "克赖斯特彻奇" to "CHC", "惠灵顿" to "WLG", "皇后镇" to "ZQN", "达尼丁" to "DUD",
            "悉尼" to "SYD", "墨尔本" to "MEL", "布里斯班" to "BNE", "珀斯" to "PER", "法兰克福" to "FRA", "阿姆斯特丹" to "AMS",
            "洛杉矶" to "LAX", "旧金山" to "SFO", "西雅图" to "SEA", "温哥华" to "YVR",
        )
    }
}
