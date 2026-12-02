// 用样例邮件测试 Code.gs 的解析规则：node test-parse.js
const assert = require('assert');
const { extractFlights } = require('./Code.gs');
const received = new Date('2026-11-28T10:00:00+08:00');
const pick = fs => fs.map(f => [f.flightNo, f.date, f.dep, f.arr].join(' ')).sort();

const cases = [
  ['结构化数据（新西兰航空风格）',
   `<html><script type="application/ld+json">{"@context":"http://schema.org","@type":"FlightReservation",
     "reservationNumber":"ABC123","reservationFor":{"@type":"Flight","flightNumber":"288",
     "airline":{"@type":"Airline","iataCode":"NZ"},"departureAirport":{"@type":"Airport","iataCode":"PVG"},
     "arrivalAirport":{"@type":"Airport","iataCode":"AKL"},"departureTime":"2026-12-05T22:40:00+08:00"}}</script>
     <p>Your booking is confirmed</p></html>`, '',
   ['NZ288 2026-12-05 PVG AKL']],
  ['携程中文出票',
   '', '【携程旅行】尊敬的旅客，您预订的12月20日 东方航空MU5101 上海虹桥(SHA)-北京首都(PEK) 08:00起飞的机票已出票，票号781-1234567890。',
   ['MU5101 2026-12-20 SHA PEK']],
  ['英文航司（往返两段）',
   '', `Flight QF 123\nDeparts Sydney (SYD) Sat 06 Dec 2026 09:15\nArrives Auckland (AKL) 14:20\n\nReturn\nFlight QF 124\nDeparts Auckland (AKL) Sun 14 Dec 2026 15:30\nArrives Sydney (SYD) 17:10`,
   ['QF123 2026-12-06 SYD AKL', 'QF124 2026-12-14 AKL SYD']],
  ['国航行程单',
   '', '航班号：CA1831  日期：2026-12-01  北京首都 T3 (PEK) → 上海虹桥 T2 (SHA)  计划起飞 07:30',
   ['CA1831 2026-12-01 PEK SHA']],
  ['GDS 缩写',
   '', 'ITINERARY\n NZ0289 05DEC AKL PVG 0950 1715',
   ['NZ289 2026-12-05  ']],
  ['携程国内机票确认（表格排版、九元航空）',
   '', '| 机票预订确认 |\n| 航司预订号：XXXXXX |\n| 广州 - 大同 \u202a|\u202c 2027年2月22日 |\n| * 所有出发到达时间均为当地时间。 |\n| 06:20 | | CAN 白云国际机场 T2 |\n| | | 九元航空有限公司 AQ1051 \u202a|\u202c 经济舱 \u202a|\u202c 波音 737-800 |\n| 09:35 | | DAT 大同云冈国际机场 T2 |\n| 2027-02-15 06:20前 | ￥363/人 |',
   ['AQ1051 2027-02-22 CAN DAT']],
  ['非航班邮件（不应识别）',
   '', 'Your order AM 10 shipped on 5 Dec. Meeting room B2 at 3 PM 12 Dec. Invoice CA-2026',
   []],
];

let ok = 0;
for (const [name, html, text, want] of cases) {
  const got = pick(extractFlights(html, text, received));
  try { assert.deepStrictEqual(got, want); ok++; console.log('✓', name, got); }
  catch { console.log('✗', name, '\n   期望', want, '\n   实际', got); }
}
console.log(`${ok}/${cases.length} 通过`);
process.exit(ok === cases.length ? 0 : 1);
