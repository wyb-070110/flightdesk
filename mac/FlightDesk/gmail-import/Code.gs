/**
 * FlightDesk · Gmail 航班自动导入（Google Apps Script）
 *
 * 在你自己的 Google 账号里运行，不用任何 AI：
 *   1. 每 10 分钟搜索新的出票/行程邮件
 *   2. 先读邮件里的结构化数据（schema.org FlightReservation，Gmail 航班卡片就是用它生成的），
 *      没有的话用规则匹配"航班号 + 附近的日期"
 *   3. 把找到的航班交给你的 FlightDesk 云端（Cloudflare Worker），由云端去重、推送到手机、
 *      放进 Mac / 安卓 app 的"邮件里发现的航班"等你确认
 *
 * 邮件正文不会离开 Google，只有"航班号、日期、起降机场、邮件标题"会发给云端。
 * 部署步骤见同目录的 README.md。
 */

const CONFIG = {
  // FlightDesk 云端地址和口令（口令就是 Mac app 设置里填的那个）
  WORKER_URL: 'https://flightdesk.<你的子域>.workers.dev',   // npx wrangler deploy 输出的地址
  API_TOKEN: '',
  // 处理过的邮件会打上这个标签，不会重复扫描
  LABEL: 'FlightDesk/已处理',
  // 只看最近多少天的邮件
  LOOKBACK_DAYS: 30,
  // 搜索关键词（Gmail 搜索语法）
  QUERY: '(航班 OR 机票 OR 行程单 OR 电子客票 OR 客票 OR 值机 OR 登机牌 OR "e-ticket" OR eticket OR itinerary ' +
         'OR "booking confirmation" OR "flight confirmation" OR "boarding pass" OR "your flight" OR "your trip") ' +
         '-category:promotions -category:social',
};

// ───────────────────────── Google 端入口 ─────────────────────────

/** 第一次运行：检查配置、创建每 10 分钟的定时器、立即扫描一次。在编辑器里选中 setup 点"运行"。 */
function setup() {
  if (!CONFIG.API_TOKEN) throw new Error('请先在 CONFIG.API_TOKEN 填入 FlightDesk 云端口令');
  const ping = UrlFetchApp.fetch(CONFIG.WORKER_URL + '/api/status', {
    headers: { Authorization: 'Bearer ' + CONFIG.API_TOKEN }, muteHttpExceptions: true,
  });
  if (ping.getResponseCode() !== 200) throw new Error('连不上云端或口令不对：HTTP ' + ping.getResponseCode());
  ScriptApp.getProjectTriggers()
    .filter(t => t.getHandlerFunction() === 'scanMail')
    .forEach(t => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('scanMail').timeBased().everyMinutes(10).create();
  Logger.log('设置完成，已创建每 10 分钟的定时扫描。');
  Logger.log('本次扫描提交 ' + scanMail() + ' 个航班。');
}

/** 定时任务：扫描新邮件，交给云端；返回提交的航班数 */
function scanMail() {
  const label = GmailApp.getUserLabelByName(CONFIG.LABEL) || GmailApp.createLabel(CONFIG.LABEL);
  const query = CONFIG.QUERY + ' newer_than:' + CONFIG.LOOKBACK_DAYS + 'd -label:"' + CONFIG.LABEL + '"';
  const threads = GmailApp.search(query, 0, 30);
  const today = isoDate(new Date());
  const found = [];
  const done = [];

  threads.forEach(thread => {
    thread.getMessages().forEach(msg => {
      let flights = [];
      try {
        flights = extractFlights(msg.getBody(), msg.getPlainBody(), msg.getDate());
      } catch (err) {
        Logger.log('解析失败：' + msg.getSubject() + ' ' + err);
      }
      flights.filter(f => f.date >= addDays(today, -1)).forEach(f => {   // 已经飞完的不要
        f.subject = msg.getSubject().slice(0, 120);
        f.from = (msg.getFrom() || '').replace(/<.*>/, '').trim().slice(0, 60);
        f.receivedAt = msg.getDate().toISOString();
        found.push(f);
      });
    });
    done.push(thread);
  });

  if (found.length > 0) {
    const resp = UrlFetchApp.fetch(CONFIG.WORKER_URL + '/api/mail', {
      method: 'post',
      contentType: 'application/json',
      headers: { Authorization: 'Bearer ' + CONFIG.API_TOKEN },
      payload: JSON.stringify({ flights: found }),
      muteHttpExceptions: true,
    });
    // 云端没收到就先不打标签，下次再试
    if (resp.getResponseCode() !== 200) {
      Logger.log('提交云端失败：HTTP ' + resp.getResponseCode() + ' ' + resp.getContentText().slice(0, 200));
      return 0;
    }
  }
  done.forEach(t => t.addLabel(label));
  return found.length;
}

// ───────────────────────── 解析（纯函数，可在 Node 里测试）─────────────────────────

/** 常见航司 IATA 二字码，用来过滤误判（例如 "AM 10"、"PM 3" 这类不是航班号） */
const AIRLINES = new Set((
  'CA MU CZ HU 3U ZH MF FM SC KN GS 9C HO JD G5 8L EU PN TV GJ DZ BK NS QW KY GX A6 DR UQ RY JR LT CN ' +
  'AQ 9H GT OQ FU GY YI Y8 CX UO HX NX CI BR AE IT B7 JX NH JL MM GK BC IJ 7G KE OZ 7C LJ TW BX ZE RS ' +
  'RF SQ TR 3K MI TG FD WE SL DD VZ VN VJ QH PR 5J Z2 MH AK D7 OD GA QZ JT ID BI AI 6E UK UL NZ QF JQ ' +
  'VA FJ EK QR EY SV WY GF KU ET MS UA AA DL AS B6 WN HA AC WS BA VS LH LX OS AF KL TK SU AY SK LO IB ' +
  'AZ EI TP SN'
).split(' '));

const MONTHS = { jan: 1, feb: 2, mar: 3, apr: 4, may: 5, jun: 6, jul: 7, aug: 8, sep: 9, sept: 9, oct: 10, nov: 11, dec: 12 };
const MON = '(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sept?|Oct|Nov|Dec)[a-z]*\\.?';

/**
 * 从一封邮件里提取航班。
 * @param {string} html  邮件 HTML（可为空）
 * @param {string} text  邮件纯文本
 * @param {Date} received 收信时间（推断没写年份的日期）
 * @return {Array<{id, flightNo, date, dep, arr, source}>}
 */
function extractFlights(html, text, received) {
  const out = {};
  const add = f => {
    if (!f.flightNo || !f.date) return;
    f.id = f.flightNo + '_' + f.date;
    if (!out[f.id] || (!out[f.id].dep && f.dep)) out[f.id] = f;
  };
  fromJsonLd(html || '').forEach(add);
  if (Object.keys(out).length === 0) fromText(text || stripHtml(html || ''), received || new Date()).forEach(add);
  return Object.keys(out).map(k => out[k]);
}

/** schema.org FlightReservation（JSON-LD） */
function fromJsonLd(html) {
  const res = [];
  const re = /<script[^>]*type=["']application\/ld\+json["'][^>]*>([\s\S]*?)<\/script>/gi;
  let m;
  while ((m = re.exec(html))) {
    let data;
    try { data = JSON.parse(decodeEntities(m[1].trim())); } catch (e) { continue; }
    walk(data, node => {
      const type = [].concat(node['@type'] || []);
      if (type.indexOf('FlightReservation') < 0 && type.indexOf('Flight') < 0) return;
      const flight = node.reservationFor || node;
      let num = String(flight.flightNumber || '').replace(/\s/g, '').toUpperCase();
      const airline = flight.airline && (flight.airline.iataCode || flight.airline.IATAcode);
      if (/^\d+$/.test(num) && airline) num = airline.toUpperCase() + num;
      const dep = flight.departureAirport && flight.departureAirport.iataCode;
      const arr = flight.arrivalAirport && flight.arrivalAirport.iataCode;
      const t = String(flight.departureTime || '');
      const date = /^\d{4}-\d{2}-\d{2}/.test(t) ? t.slice(0, 10) : '';
      if (/^[A-Z0-9]{2}\d{1,4}$/.test(num)) {
        res.push({ flightNo: num, date: date, dep: dep || '', arr: arr || '', source: 'schema' });
      }
    });
  }
  return res;
}

function walk(node, fn) {
  if (Array.isArray(node)) { node.forEach(n => walk(n, fn)); return; }
  if (!node || typeof node !== 'object') return;
  fn(node);
  Object.keys(node).forEach(k => { if (typeof node[k] === 'object') walk(node[k], fn); });
}

/** 纯文本规则：航班号 + 附近最近的日期（+ 附近的起降三字码） */
function fromText(text, received) {
  const flat = text.replace(/ /g, ' ');
  const dates = findDates(flat, received);
  const res = [];
  const re = /(?:^|[^A-Za-z0-9])([A-Z][A-Z0-9]|[0-9][A-Z])\s?(\d{2,4})(?![0-9A-Za-z])/g;
  let m;
  while ((m = re.exec(flat))) {
    const code = m[1];
    if (!AIRLINES.has(code)) continue;
    const pos = m.index + m[0].indexOf(code);
    let best = null;
    dates.forEach(d => {
      const dist = Math.abs(d.pos - pos);
      if (dist <= 300 && (!best || dist < best.dist)) best = { date: d.date, dist: dist };
    });
    if (!best) continue;
    // 先往后找起降机场（避免往返行程里抓到上一段的），找不到再扩大到前面
    let route = findRoute(flat.slice(pos, pos + 220));
    if (!route[0]) route = findRoute(flat.slice(Math.max(0, pos - 160), pos + 220));
    res.push({ flightNo: code + String(parseInt(m[2], 10)), date: best.date, dep: route[0], arr: route[1], source: 'text' });
  }
  return res;
}

function findDates(text, received) {
  const year = received.getFullYear();
  const out = [];
  const push = (pos, y, mo, d, hasYear) => {
    if (mo < 1 || mo > 12 || d < 1 || d > 31) return;
    let date = new Date(Date.UTC(y, mo - 1, d));
    if (date.getUTCMonth() !== mo - 1) return; // 2 月 30 日之类
    // 没写年份且比收信日期早了 2 个月以上 → 算明年
    if (!hasYear && date < new Date(received.getTime() - 60 * 86400000)) date = new Date(Date.UTC(y + 1, mo - 1, d));
    out.push({ pos: pos, date: date.toISOString().slice(0, 10) });
  };
  let m;
  // 2026-12-05 / 2026/12/5 / 2026.12.05 / 2026年12月5日
  const iso = /(20\d{2})\s*[-\/.年]\s*(\d{1,2})\s*[-\/.月]\s*(\d{1,2})/g;
  while ((m = iso.exec(text))) {
    // 「2027-02-15 06:20前 ￥363」这种是退改截止时间，不是航班日期
    if (/^\s*\d{1,2}:\d{2}\s*[前后]/.test(text.slice(m.index + m[0].length, m.index + m[0].length + 12))) continue;
    push(m.index, +m[1], +m[2], +m[3], true);
  }
  // 12月5日（没年份）
  const cn = /(?:^|[^\d年])(\d{1,2})月(\d{1,2})日/g;
  while ((m = cn.exec(text))) push(m.index + m[0].indexOf(m[1]), year, +m[1], +m[2], false);
  // 5 Dec 2026 / 05DEC26 / 5 December
  const dmy = new RegExp('(?:^|[^\\dA-Za-z])(\\d{1,2})\\s?' + MON + '(?:,?\\s?(\\d{4}|\\d{2})(?!\\d))?', 'gi');
  while ((m = dmy.exec(text))) {
    const y = m[3] ? (m[3].length === 2 ? 2000 + +m[3] : +m[3]) : year;
    push(m.index + m[0].indexOf(m[1]), y, MONTHS[m[2].toLowerCase().slice(0, 3)] || MONTHS[m[2].toLowerCase()], +m[1], !!m[3]);
  }
  // Dec 5, 2026 / December 5th
  const mdy = new RegExp('(?:^|[^A-Za-z])' + MON + '\\s(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s(\\d{4}))?(?!\\d)', 'gi');
  while ((m = mdy.exec(text))) {
    push(m.index + m[0].indexOf(m[1]), m[3] ? +m[3] : year, MONTHS[m[1].toLowerCase().slice(0, 3)], +m[2], !!m[3]);
  }
  return out;
}

/** 在一段文字里找 "PVG → AKL"、"PVG-AKL"、"(PVG) … (AKL)"、"CAN 白云国际机场 … DAT 大同云冈国际机场" 这类起降三字码 */
function findRoute(chunk) {
  const pair = /\b([A-Z]{3})\b\s*(?:-|–|—|→|->|>|to|至|飞往)\s*\b([A-Z]{3})\b/.exec(chunk);
  if (pair && pair[1] !== pair[2]) return [pair[1], pair[2]];
  const paren = [];
  const re = /[(（]([A-Z]{3})[)）]/g;
  let m;
  while ((m = re.exec(chunk)) && paren.length < 2) if (paren.indexOf(m[1]) < 0) paren.push(m[1]);
  if (paren.length === 2) return paren;
  // 携程邮件：「CAN 白云国际机场 T2 … DAT 大同云冈国际机场 T2」
  const named = [];
  const re2 = /\b([A-Z]{3})\s+[\u4e00-\u9fff]{2,12}机场/g;
  while ((m = re2.exec(chunk)) && named.length < 2) if (named.indexOf(m[1]) < 0) named.push(m[1]);
  return named.length === 2 ? named : ['', ''];
}

function stripHtml(html) {
  return decodeEntities(html.replace(/<style[\s\S]*?<\/style>/gi, ' ').replace(/<script[\s\S]*?<\/script>/gi, ' ')
    .replace(/<br\s*\/?>|<\/(p|div|tr|li|h\d)>/gi, '\n').replace(/<[^>]+>/g, ' '));
}

function decodeEntities(s) {
  return s.replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/&lt;/g, '<').replace(/&gt;/g, '>');
}

function isoDate(d) {
  return Utilities.formatDate(d, Session.getScriptTimeZone(), 'yyyy-MM-dd');
}

function addDays(iso, n) {
  const d = new Date(iso + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

// Node 测试用；在 Google 里 module 不存在，这段不会执行
if (typeof module !== 'undefined') module.exports = { extractFlights, findDates, findRoute };
