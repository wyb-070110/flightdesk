// 航司标志与所属联盟，数据来自 soaring-symbols（https://github.com/soaring-symbols/soaring-symbols）。
// 标志是各航司的商标，不随本仓库分发：云端按需从 jsDelivr 取（固定版本），客户端下载后本地缓存。
// 公开接口（不需要口令，里面没有任何用户数据）：
//   GET /airlines.json              → { airlines: { MU: { name, color, alliance } }, alliances: { skyteam: { name, zh } } }
//   GET /airline/MU.svg             → 航司图标（彩色）
//   GET /alliance/skyteam.svg       → 联盟图标

const VERSION = "0.6.1";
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
  memo = { at: Date.now(), index };
  return index;
}

/** 处理公开的标志路由；不是这些路径就返回 undefined */
export async function brandRoute(path: string): Promise<Response | undefined> {
  if (path === "/airlines.json") {
    return new Response(JSON.stringify(await brandIndex()), {
      headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": `public, max-age=${DAY}` },
    });
  }
  let m = /^\/airline\/([A-Za-z0-9]{2})\.svg$/.exec(path);
  if (m) {
    const a = (await brandIndex()).airlines[m[1].toUpperCase()];
    return a ? svg(`airlines/${a.slug}/icon.svg`) : notFound();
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

async function cdnJson<T>(file: string): Promise<T> {
  const r = await fetch(`${CDN}/${file}`, { cf: { cacheTtl: DAY, cacheEverything: true } } as RequestInit);
  if (!r.ok) throw new Error(`soaring-symbols ${file}: HTTP ${r.status}`);
  return r.json() as Promise<T>;
}

const notFound = () => new Response("not found", { status: 404, headers: { "Cache-Control": `public, max-age=${DAY}` } });
