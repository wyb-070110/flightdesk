// 航司标志与所属联盟，数据来自 soaring-symbols（https://github.com/soaring-symbols/soaring-symbols）。
// 标志是各航司的商标，不随本仓库分发：云端按需从 jsDelivr 取（固定版本），客户端下载后本地缓存。
// 公开接口（不需要口令，里面没有任何用户数据）：
//   GET /airlines.json              → { airlines: { MU: { name, color, alliance } }, alliances: { skyteam: { name, zh } } }
//   GET /airline/MU.svg             → 航司图标（彩色）
//   GET /alliance/skyteam.svg       → 联盟图标

const VERSION = "0.6.1";
/** soaring-symbols 没收录的航司（多是国内中小航司），图标改从 Kiwi 的公开航司图片取 PNG，包成 SVG 给客户端 */
const KIWI = "https://images.kiwi.com/airlines/128";
const CDN = `https://cdn.jsdelivr.net/npm/soaring-symbols@${VERSION}/dist`;
const DAY = 86400;

/** 联盟中文名 */
const ALLIANCE_ZH: Record<string, string> = {
  "star-alliance": "星空联盟",
  skyteam: "天合联盟",
  oneworld: "寰宇一家",
  "vanilla-alliance": "香草联盟",
  "u-fly-alliance": "优行联盟",
  "value-alliance": "价值联盟",
};

interface RawAirline { name: string; slug: string; iata?: string; alliance?: string | null; branding?: { primary_color?: string } }
interface RawAlliance { name: string; slug: string }

export interface BrandIndex {
  airlines: Record<string, { name: string; slug: string; color?: string; alliance?: string }>;
  alliances: Record<string, { name: string; zh: string }>;
}

/**
 * 补充航司：二字码 → 名称。只列逐个看过、Kiwi 上确实是这家航司标志的；
 * Kiwi 对没有的代码返回一张通用占位图（如 YI），对已被别家重用的代码给的是别家（如 GY、MI），这些都不列。
 */
export const FALLBACK_AIRLINES: Record<string, string> = {
  FM: "Shanghai Airlines", KN: "China United Airlines", GS: "Tianjin Airlines", "9C": "Spring Airlines",
  JD: "Capital Airlines", G5: "China Express Airlines", "8L": "Lucky Air", EU: "Chengdu Airlines",
  PN: "West Air", TV: "Tibet Airlines", GJ: "Loong Air", DZ: "Donghai Airlines", BK: "Okay Airways",
  NS: "Hebei Airlines", QW: "Qingdao Airlines", KY: "Kunming Airlines", GX: "GX Airlines",
  A6: "Air Travel", DR: "Ruili Airlines", UQ: "Urumqi Air", RY: "Jiangxi Air", JR: "Joy Air",
  LT: "LongJiang Airlines", CN: "Grand China Air", AQ: "9 Air", "9H": "Air Changan", GT: "Air Guilin",
  OQ: "Chongqing Airlines", FU: "Fuzhou Airlines", Y8: "Suparna Airlines", HX: "Hong Kong Airlines",
  NX: "Air Macau", AE: "Mandarin Airlines", IT: "Tigerair Taiwan", B7: "UNI Air", BC: "Skymark Airlines",
  IJ: "Spring Japan", "7G": "StarFlyer", "7C": "Jeju Air", BX: "Air Busan", ZE: "Eastar Jet",
  RS: "Air Seoul", RF: "Aero K", "3K": "Jetstar Asia", DD: "Nok Air", VZ: "Thai Vietjet Air",
  D7: "AirAsia X", OD: "Batik Air Malaysia", ID: "Batik Air", UK: "Vistara", UL: "SriLankan Airlines",
  HA: "Hawaiian Airlines", SU: "Aeroflot",
};

let memo: { at: number; index: BrandIndex } | undefined;

/** 把 soaring-symbols 的目录整理成"二字码 → 航司"的索引（Worker 实例内缓存 1 天） */
export async function brandIndex(): Promise<BrandIndex> {
  if (memo && Date.now() - memo.at < DAY * 1000) return memo.index;
  const [airlines, alliances] = await Promise.all([
    cdnJson<RawAirline[]>("airlines.json"),
    cdnJson<RawAlliance[]>("alliances.json"),
  ]);
  const allianceByName = new Map(alliances.map(a => [a.name.toLowerCase(), a.slug]));
  const index: BrandIndex = { airlines: {}, alliances: {} };
  for (const a of alliances) index.alliances[a.slug] = { name: a.name, zh: ALLIANCE_ZH[a.slug] ?? a.name };
  for (const a of airlines) {
    const code = a.iata?.toUpperCase();
    if (!code || !/^[A-Z0-9]{2}$/.test(code)) continue;
    // 同一个二字码有客运和货运两条时（如 QR），用客运那条
    const existing = index.airlines[code];
    if (existing && /cargo/i.test(a.name)) continue;
    index.airlines[code] = {
      name: a.name,
      slug: a.slug,
      color: a.branding?.primary_color,
      alliance: a.alliance ? allianceByName.get(a.alliance.toLowerCase()) : undefined,
    };
  }
  for (const [code, name] of Object.entries(FALLBACK_AIRLINES)) {
    if (!index.airlines[code]) index.airlines[code] = { name, slug: `kiwi-${code}` };
  }
  memo = { at: Date.now(), index };
  return index;
}

/** 处理公开的标志路由；不是这些路径就返回 undefined */
export async function brandRoute(path: string): Promise<Response | undefined> {
  if (path === "/airlines.json") {
    return new Response(JSON.stringify(await brandIndex()), {
      // 目录会补充新航司：只缓存 1 小时（客户端自己每天才取一次），免得 macOS 的系统缓存把旧目录留一整天
      headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "public, max-age=3600" },
    });
  }
  let m = /^\/airline\/([A-Za-z0-9]{2})\.svg$/.exec(path);
  if (m) {
    const a = (await brandIndex()).airlines[m[1].toUpperCase()];
    if (!a) return notFound();
    return a.slug.startsWith("kiwi-") ? pngAsSvg(`${KIWI}/${a.slug.slice(5)}.png`) : svg(`airlines/${a.slug}/icon.svg`);
  }
  m = /^\/alliance\/([a-z-]+)\.svg$/.exec(path);
  if (m) {
    return (await brandIndex()).alliances[m[1]] ? svg(`alliances/${m[1]}/icon.svg`) : notFound();
  }
}

async function svg(file: string): Promise<Response> {
  const r = await fetch(`${CDN}/${file}`, { cf: { cacheTtl: 30 * DAY, cacheEverything: true } } as RequestInit);
  if (!r.ok) return notFound();
  return new Response(r.body, {
    headers: { "Content-Type": "image/svg+xml", "Cache-Control": `public, max-age=${30 * DAY}, immutable` },
  });
}

/** 把 PNG 包成 SVG（客户端只认 SVG；安卓 AndroidSVG 和 macOS 都能画内嵌的 data: 图片） */
export function wrapPng(png: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < png.length; i += 0x8000) bin += String.fromCharCode(...png.subarray(i, i + 0x8000));
  const uri = `data:image/png;base64,${btoa(bin)}`;
  return `<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 128 128" width="128" height="128">` +
    `<image width="128" height="128" href="${uri}" xlink:href="${uri}"/></svg>`;
}

async function pngAsSvg(url: string): Promise<Response> {
  const r = await fetch(url, { headers: { "User-Agent": "FlightDesk/1.0" }, cf: { cacheTtl: 30 * DAY, cacheEverything: true } } as RequestInit);
  if (!r.ok || !(r.headers.get("Content-Type") ?? "").includes("png")) return notFound();
  return new Response(wrapPng(new Uint8Array(await r.arrayBuffer())), {
    headers: { "Content-Type": "image/svg+xml", "Cache-Control": `public, max-age=${30 * DAY}, immutable` },
  });
}

async function cdnJson<T>(file: string): Promise<T> {
  const r = await fetch(`${CDN}/${file}`, { cf: { cacheTtl: DAY, cacheEverything: true } } as RequestInit);
  if (!r.ok) throw new Error(`soaring-symbols ${file}: HTTP ${r.status}`);
  return r.json() as Promise<T>;
}

const notFound = () => new Response("not found", { status: 404, headers: { "Cache-Control": `public, max-age=${DAY}` } });
