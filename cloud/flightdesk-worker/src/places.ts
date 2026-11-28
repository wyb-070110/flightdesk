// 把用户输入的"出发地/到达地"解析成飞常准的查询参数：
// - 城市名（北京、上海、东京……）→ 城市代码，查该城市所有机场（北京 = 首都 PEK + 大兴 PKX）
// - 三字码 → 只查这个机场（SHA = 虹桥，PVG = 浦东）；BJS、TYO、LON 这类城市代码按城市查
// 单机场城市（广州、奥克兰……）的城市名直接换成机场代码，最稳。

export interface Place {
  code: string;
  city: boolean;   // true → 用 depcity/arrcity；false → 用 dep/arr
}

/** 多机场城市：城市代码 */
const MULTI: Record<string, string> = {
  北京: "BJS", beijing: "BJS",
  上海: "SHA", shanghai: "SHA",
  成都: "CTU", chengdu: "CTU",
  台北: "TPE", taipei: "TPE",
  东京: "TYO", tokyo: "TYO",
  大阪: "OSA", osaka: "OSA",
  首尔: "SEL", seoul: "SEL",
  曼谷: "BKK", bangkok: "BKK",
  伦敦: "LON", london: "LON",
  巴黎: "PAR", paris: "PAR",
  纽约: "NYC", "new york": "NYC",
  伊斯坦布尔: "IST", istanbul: "IST",
  莫斯科: "MOW", moscow: "MOW",
  米兰: "MIL", milan: "MIL",
  罗马: "ROM", rome: "ROM",
};

/** 单机场城市：机场代码 */
const SINGLE: Record<string, string> = {
  广州: "CAN", 深圳: "SZX", 重庆: "CKG", 昆明: "KMG", 西安: "XIY", 杭州: "HGH", 南京: "NKG", 武汉: "WUH",
  长沙: "CSX", 厦门: "XMN", 福州: "FOC", 青岛: "TAO", 天津: "TSN", 沈阳: "SHE", 大连: "DLC", 哈尔滨: "HRB",
  郑州: "CGO", 三亚: "SYX", 海口: "HAK", 乌鲁木齐: "URC", 兰州: "LHW", 南宁: "NNG", 贵阳: "KWE", 拉萨: "LXA",
  香港: "HKG", 澳门: "MFM", 新加坡: "SIN", 吉隆坡: "KUL", 迪拜: "DXB", 多哈: "DOH",
  奥克兰: "AKL", 基督城: "CHC", 克赖斯特彻奇: "CHC", 惠灵顿: "WLG", 皇后镇: "ZQN", 达尼丁: "DUD",
  悉尼: "SYD", 墨尔本: "MEL", 布里斯班: "BNE", 珀斯: "PER",
  法兰克福: "FRA", 阿姆斯特丹: "AMS", 洛杉矶: "LAX", 旧金山: "SFO", 西雅图: "SEA", 温哥华: "YVR",
  guangzhou: "CAN", shenzhen: "SZX", chongqing: "CKG", hangzhou: "HGH", "hong kong": "HKG", singapore: "SIN",
  auckland: "AKL", christchurch: "CHC", wellington: "WLG", queenstown: "ZQN", sydney: "SYD", melbourne: "MEL",
};

/** 输入的三字码本身就是城市代码（不是某个机场） */
const CITY_CODES = new Set(["BJS", "TYO", "OSA", "SEL", "LON", "PAR", "NYC", "MOW", "MIL", "ROM", "YTO", "YMQ", "WAS", "CHI", "STO", "BUE", "SAO", "RIO", "JKT"]);

export function resolvePlace(input: string): Place | undefined {
  const raw = input.trim();
  if (!raw) return;
  const name = raw.replace(/(市|机场|国际机场)$/, "");
  const lower = name.toLowerCase();
  if (MULTI[name] || MULTI[lower]) return { code: MULTI[name] ?? MULTI[lower], city: true };
  if (SINGLE[name] || SINGLE[lower]) return { code: SINGLE[name] ?? SINGLE[lower], city: false };
  const up = raw.toUpperCase();
  if (/^[A-Z]{3}$/.test(up)) return { code: up, city: CITY_CODES.has(up) };
}
