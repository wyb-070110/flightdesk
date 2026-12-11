// FlightDesk 云端：Cloudflare Worker + D1
// - 唯一的数据源：关注列表、轨迹、邮件待确认都存在 D1
// - 每 5 分钟定时任务：按自适应间隔查飞常准，状态变化推 ntfy
// - Mac / 安卓 / Gmail 脚本都通过 /api/* 读写（Bearer token）
import {
  VariFlight, VariFlightError, flightId, iso, best, delayMinutes, hm, fixZones, localDate,
  type Flight, type TrackPoint, type WeatherDay, type Phase,
} from "./variflight";
import { parseServiceAccount, accessToken, sendToDevice, type FcmMessage } from "./fcm";
import { airportPlace, fetchForecast, type Place } from "./weather";
import { resolvePlace } from "./places";
import { brandRoute } from "./brands";
import { pollInterval, landingSummary, shouldPin, needVariflight } from "./schedule";
import {
  AeroAPI, AERO_PRICE, flightsWindow, pickFlight, scheduleUnchanged, splitFlightNo, mergeAero, aeroPosition, type AeroState,
} from "./aeroapi";
import { DRIVE_SCOPE, listFolder, pickLatest, downloadFile, type ApkRelease } from "./appupdate";

type D1Database = any;

export interface Env {
  DB: D1Database;
  API_TOKEN: string;
  VARIFLIGHT_KEY?: string;
  VARIFLIGHT_URL?: string;
  AEROAPI_KEY?: string;            // FlightAware AeroAPI key（wrangler secret）：配了就日常刷新走它，飞常准只拿细节
  AEROAPI_MONTHLY_BUDGET?: string; // 每月 FlightAware 花费上限（美元，默认 4.5，免费额度是 $5）
  NTFY_SERVER?: string;
  NTFY_TOPIC?: string;
  FCM_SERVICE_ACCOUNT?: string; // Firebase 服务账号 JSON（wrangler secret），配置后同时推送到安卓 app
  POLL_MINUTES?: string;     // 起飞前 4 小时内及飞行中的刷新间隔
  DAILY_CALL_LIMIT?: string;
  AUTO_WATCH?: string;
  APP_DRIVE_FOLDER?: string; // 安卓安装包所在的 Google Drive 文件夹 id（共享给 FCM 服务账号即可，不用公开）       // 邮件 / 短信里发现的航班直接关注（默认）；"false" 改回等你确认  // 每天最多调用飞常准几次（按北京时间算天）
}

export interface Watched { flight: Flight; track: TrackPoint[]; addedAt: string; lastError?: string }
interface MailFlight { id: string; flightNo: string; date: string; dep?: string; arr?: string; subject?: string; from?: string; receivedAt?: string; source?: string }

class HttpError extends Error { constructor(readonly status: number, message: string) { super(message); } }

const PHASE_LABEL: Record<Phase, string> = {
  scheduled: "计划", checkIn: "值机中", boarding: "登机中", boardingClosed: "登机结束", departed: "已起飞",
  arrived: "已到达", delayed: "延误", cancelled: "取消", diverted: "备降", returned: "返航", unknown: "未知",
};

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    try {
      return await route(req, env);
    } catch (e: any) {
      const status = e instanceof HttpError ? e.status : e instanceof VariFlightError ? e.status : 500;
      return json({ error: e?.message ?? String(e) }, status);
    }
  },
  async scheduled(_evt: unknown, env: Env, ctx: { waitUntil(p: Promise<unknown>): void }) {
    ctx.waitUntil(runCron(env));
  },
};

// ───────────────────────── 路由 ─────────────────────────

async function route(req: Request, env: Env): Promise<Response> {
  const url = new URL(req.url);
  const path = url.pathname.replace(/\/+$/, "");
  if (path === "" || path === "/health") return json({ ok: true, service: "flightdesk" });
  // 航司标志 / 联盟：公开、可缓存，不需要口令
  const brand = await brandRoute(path);
  if (brand) return brand;
  if (!path.startsWith("/api/")) throw new HttpError(404, "not found");
  authorize(req, url, env);

  const m = req.method;
  const seg = path.split("/").slice(2).map(decodeURIComponent); // ["flights", id, "refresh"]
  const body = async () => (await req.json().catch(() => ({}))) as any;

  switch (seg[0]) {
    case "status":
      return json(await status(env));
    case "flights":
      if (m === "GET" && seg.length === 1) return json({ flights: await listWatched(env) });
      if (m === "POST" && seg.length === 1) {
        const b = await body();
        // 客户端刚查到的完整航班数据可以直接存，省一次飞常准查询（¥0.5）
        if (b.flight && typeof b.flight === "object") return json(await storeFlight(env, b.flight), 201);
        return json(await addFlight(env, String(b.flightNo ?? ""), String(b.date ?? ""), b.dep ? String(b.dep) : undefined), 201);
      }
      if (m === "DELETE" && seg.length === 2) {
        await env.DB.prepare("DELETE FROM flights WHERE id = ?").bind(seg[1]).run();
        return json({ ok: true });
      }
      if (m === "POST" && seg[2] === "refresh") {
        const row = await env.DB.prepare("SELECT * FROM flights WHERE id = ?").bind(seg[1]).first();
        if (!row) throw new HttpError(404, "航班不在关注列表里");
        return json(await refresh(env, row));
      }
      break;
    case "search": {
      const date = needDate(url.searchParams.get("date"));
      const fnum = url.searchParams.get("fnum");
      if (fnum) {
        const flights = await withBudget(env, () => vf(env).flightsByNumber(normNo(fnum), date));
        return json({ flights: await enrichFlights(env, flights) });
      }
      const dep = url.searchParams.get("dep"), arr = url.searchParams.get("arr");
      if (dep && arr) {
        const from = resolvePlace(dep), to = resolvePlace(arr);
        if (!from) throw new HttpError(400, `不认识"${dep}"，请填城市名或机场三字码（如 北京 / PEK）`);
        if (!to) throw new HttpError(400, `不认识"${arr}"，请填城市名或机场三字码（如 上海 / SHA）`);
        const flights = await withBudget(env, () => vf(env).flightsByRoute(from, to, date));
        return json({ flights: await enrichFlights(env, flights) });
      }
      throw new HttpError(400, "需要 fnum，或 dep + arr");
    }
    case "airports": {
      if (m === "GET" && seg.length === 2) {
        const code = seg[1].trim().toUpperCase();
        const row = await env.DB.prepare("SELECT * FROM airports WHERE code = ?").bind(code).first();
        if (!row) throw new HttpError(404, `未找到机场 ${code}`);
        return json({ airport: row });
      }
      if (m === "GET" && seg.length === 1) {
        const q = (url.searchParams.get("q") ?? "").trim();
        if (!q) return json({ airports: [] });
        const upper = q.toUpperCase();
        const { results } = await env.DB.prepare(
          `SELECT code, name, lat, lon, tz, country, continent FROM airports
           WHERE code LIKE ? OR name LIKE ?
           ORDER BY CASE WHEN code = ? THEN 0 WHEN code LIKE ? THEN 1 ELSE 2 END, code
           LIMIT 20`,
        ).bind(`${upper}%`, `%${q}%`, upper, `${upper}%`).all();
        return json({ airports: results ?? [] });
      }
      break;
    }
    case "weather": {
      const airport = (url.searchParams.get("airport") ?? "").toUpperCase();
      const lat = Number(url.searchParams.get("lat")), lon = Number(url.searchParams.get("lon"));
      const place = Number.isFinite(lat) && Number.isFinite(lon) && url.searchParams.has("lat")
        ? { lat, lon, tz: url.searchParams.get("tz") || "auto" } : undefined;
      return json({ days: await weather(env, airport, place) });
    }
    case "mail":
      if (m === "GET" && seg.length === 1) return json({ flights: await listMail(env) });
      if (m === "POST" && seg.length === 1) return json(await receiveMail(env, (await body()).flights ?? []));
      if (m === "POST" && seg.length === 3 && (seg[2] === "accept" || seg[2] === "ignore")) {
        return json(await resolveMail(env, seg[1], seg[2] === "accept"));
      }
      break;
    case "app":
      // 安卓自动更新：GET /api/app/latest → 最新版信息；GET /api/app/apk?v=<versionCode> → 下载
      if (m === "GET" && seg[1] === "latest") return json(await latestApp(env));
      if (m === "GET" && seg[1] === "apk") return await appApk(env, Number(url.searchParams.get("v")));
      break;
    case "test-push":
      return json({ sent: await push(env, "FlightDesk 测试推送", "云端推送已经配置好了 ✈️"), channels: await lastPushChannels(env) });
    case "devices":
      if (m === "GET" && seg.length === 1) return json({ devices: await listDevices(env) });
      if (m === "POST" && seg.length === 1) return json(await registerDevice(env, await body()), 201);
      if (m === "DELETE" && seg.length === 2) {
        await env.DB.prepare("DELETE FROM devices WHERE token = ?").bind(seg[1]).run();
        return json({ ok: true });
      }
      break;
  }
  throw new HttpError(404, "not found");
}

function authorize(req: Request, url: URL, env: Env) {
  if (!env.API_TOKEN) throw new HttpError(500, "Worker 没有配置 API_TOKEN");
  const h = req.headers.get("Authorization") ?? "";
  const token = h.startsWith("Bearer ") ? h.slice(7) : url.searchParams.get("token") ?? "";
  if (token.length !== env.API_TOKEN.length || !timingSafeEqual(token, env.API_TOKEN)) throw new HttpError(401, "unauthorized");
}

function timingSafeEqual(a: string, b: string) {
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

// ───────────────────────── 关注列表 ─────────────────────────

function rowToWatched(r: any): Watched {
  const w: Watched = { flight: JSON.parse(r.data), track: JSON.parse(r.track || "[]"), addedAt: r.added_at };
  if (r.last_error) w.lastError = r.last_error;
  return w;
}

async function listWatched(env: Env): Promise<Watched[]> {
  const { results } = await env.DB.prepare("SELECT * FROM flights ORDER BY date, flight_no").all();
  return (results ?? []).map(rowToWatched);
}

async function addFlight(env: Env, flightNo: string, date: string, dep?: string): Promise<Watched> {
  const fnum = normNo(flightNo);
  if (!/^[A-Z0-9]{2}\d{1,4}$/.test(fnum)) throw new HttpError(400, "航班号格式不对，例如 MU5101");
  needDate(date);
  const list = await withBudget(env, () => vf(env).flightsByNumber(fnum, date));
  const f = list.find(x => !dep || x.origin.code === dep.toUpperCase()) ?? list[0];
  if (!f) throw new HttpError(404, `没有找到 ${fnum} ${date}`);
  return storeFlight(env, f);
}

/** 从 D1 airports 表补全航班起降机场的坐标、时区和名称（兼容旧库无 airports 表时静默跳过） */
async function enrichFlights(env: Env, flights: Flight[]): Promise<Flight[]> {
  if (!flights.length) return flights;
  const codes = [...new Set(flights.flatMap(f => [f.origin?.code, f.destination?.code, f.previous?.origin?.code, f.previous?.destination?.code])
    .filter((c): c is string => !!c && c !== "???").map(c => c.toUpperCase()))];
  if (!codes.length) return flights;
  try {
    const placeholders = codes.map(() => "?").join(",");
    const { results } = await env.DB.prepare(
      `SELECT code, name, lat, lon, tz FROM airports WHERE code IN (${placeholders})`,
    ).bind(...codes).all();
    const byCode = new Map<string, any>();
    for (const r of results ?? []) byCode.set(String((r as any).code).toUpperCase(), r);
    for (const f of flights) {
      // 时区：内置表没有的机场按完整机场表纠正（含前序航班），时间跟着重算
      fixZones(f, code => byCode.get(code)?.tz || undefined);
      for (const ap of [f.origin, f.destination]) {
        const hit = ap?.code ? byCode.get(ap.code.toUpperCase()) : undefined;
        if (!hit) continue;
        if (!ap.name) ap.name = hit.name;
        if (ap.latitude == null && hit.lat != null) ap.latitude = Number(hit.lat);
        if (ap.longitude == null && hit.lon != null) ap.longitude = Number(hit.lon);
      }
    }
  } catch { /* 测试内存库或未初始化表时跳过 */ }
  return flights;
}

/** 存入关注列表（已存在则更新数据） */
async function storeFlight(env: Env, f: Flight): Promise<Watched> {
  if (!f.flightNo || !/^[A-Z0-9]{2}\d{1,4}$/.test(f.flightNo) || !/^\d{4}-\d{2}-\d{2}$/.test(f.date ?? "") || !f.origin?.code
      || !f.destination?.code || !f.departure || !f.arrival || !f.phase) {
    throw new HttpError(400, "航班数据不完整");
  }
  if (f.isDemo) throw new HttpError(400, "演示数据不能存到云端");
  f.isDemo = false;
  await enrichFlights(env, [f]);
  f.id = flightId(f);
  f.shareCodes ??= [];
  f.raw ??= {};
  const now = iso(Date.now());
  await env.DB.prepare(
    `INSERT INTO flights (id, flight_no, date, dep, data, track, added_at, last_polled)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(id) DO UPDATE SET data = excluded.data, last_polled = excluded.last_polled, last_error = NULL`,
  ).bind(f.id, f.flightNo, f.date, f.origin.code, JSON.stringify(f), JSON.stringify(f.position ? [f.position] : []), now, Date.now()).run();
  const row = await env.DB.prepare("SELECT * FROM flights WHERE id = ?").bind(f.id).first();
  return rowToWatched(row);
}

/** 刷新一个关注中的航班：查数据源 → 对比 → 推送 → 存库 */
async function refresh(env: Env, row: any): Promise<Watched> {
  const old: Flight = JSON.parse(row.data);
  const track: TrackPoint[] = JSON.parse(row.track || "[]");
  const now = Date.now();
  const st = await getAeroState(env, old.id);
  try {
    let fresh: Flight | undefined;
    // 日常刷新走 FlightAware（免费额度内）；需要登机口 / 行李转盘等细节、或者 FlightAware 查不到时才用飞常准
    if (env.AEROAPI_KEY && !needVariflight(old, st.lastVf ?? 0, now)) {
      const r = await viaAero(env, old, st, now);
      if (r.kind === "same") {
        await env.DB.prepare("UPDATE flights SET last_polled = ?, last_error = NULL WHERE id = ?").bind(now, old.id).run();
        return rowToWatched({ ...row, last_polled: now, last_error: null });
      }
      if (r.kind === "ok") {
        fresh = r.flight;
        await setMeta(env, `aero:${old.id}`, JSON.stringify(r.state));
      } else console.log(`${old.flightNo} 改用飞常准：${r.why}`);
    }
    if (!fresh) {
      const list = await withBudget(env, () => vf(env).flightsByNumber(old.flightNo, old.date));
      fresh = list.find(x => x.origin.code === old.origin.code) ?? list[0];
      if (!fresh) throw new HttpError(404, "数据源里找不到这个航班了");
      await enrichFlights(env, [fresh]);
      fresh.id = old.id; // 保持 id 稳定
      if (fresh.phase === "departed" && fresh.registration) {
        const reg = fresh.registration;
        const pos = await withBudget(env, () => vf(env).position(reg)).catch(() => undefined);
        if (pos) fresh.position = pos;
      }
      await setMeta(env, `aero:${old.id}`, JSON.stringify({ ...st, lastVf: now }));
    }
    if (fresh.position) {
      const last = track[track.length - 1];
      if (!last || last.latitude !== fresh.position.latitude || last.longitude !== fresh.position.longitude) track.push(fresh.position);
    }
    await env.DB.prepare("UPDATE flights SET data = ?, track = ?, last_polled = ?, last_error = NULL WHERE id = ?")
      .bind(JSON.stringify(fresh), JSON.stringify(track.slice(-500)), Date.now(), old.id).run();
    const changes = old.phase !== "arrived" && fresh.phase === "arrived"
      ? [landingSummary(fresh, await nextWatchedFrom(env, fresh))]
      : diff(old, fresh);
    for (const c of changes) await push(env, c.title, c.body, 4, { type: "flight", flightId: old.id });
    return { flight: fresh, track, addedAt: row.added_at };
  } catch (e: any) {
    await env.DB.prepare("UPDATE flights SET last_polled = ?, last_error = ? WHERE id = ?")
      .bind(Date.now(), String(e?.message ?? e).slice(0, 300), old.id).run();
    throw e;
  }
}

// ───────────────────────── 定时任务 ─────────────────────────

export async function runCron(env: Env): Promise<{ checked: number; refreshed: number; errors: string[] }> {
  const now = Date.now();
  const minutes = Number(env.POLL_MINUTES ?? 10);
  const { results } = await env.DB.prepare("SELECT * FROM flights").all();
  let refreshed = 0;
  const errors: string[] = [];
  for (const row of results ?? []) {
    const f: Flight = JSON.parse(row.data);
    // 起飞前 2 小时：给安卓发一次 "pin" 信号，手机显示常驻通知（值机柜台 / 入口 / 登机口 / 倒计时），不花飞常准额度
    if (shouldPin(f, now)) {
      const key = `pin:${f.id ?? row.id}`;
      if (!(await env.DB.prepare("SELECT 1 FROM meta WHERE k = ?").bind(key).first())) {
        await pushFcm(env, { title: `${f.flightNo} 起飞前 2 小时`, body: "", data: { type: "pin", flightId: f.id ?? row.id } });
        await setMeta(env, key, String(now));
      }
    }
    const interval = pollInterval(f, minutes, now);
    if (interval === undefined || now - (row.last_polled ?? 0) < interval * 1000 - 30_000) continue;
    if (!env.VARIFLIGHT_KEY && !env.AEROAPI_KEY) break;
    try {
      await refresh(env, row);
      refreshed++;
    } catch (e: any) {
      errors.push(`${f.flightNo}: ${e?.message ?? e}`);
      if (e instanceof HttpError && e.status === 429) break; // 今日额度用完
    }
  }
  // 清理：到达/取消超过 7 天的航班、60 天前的邮件回执
  await env.DB.prepare("DELETE FROM flights WHERE date < ?").bind(shanghaiDate(now - 7 * 86400_000)).run();
  await env.DB.prepare("DELETE FROM mail_seen WHERE at < ?").bind(now - 60 * 86400_000).run();
  await env.DB.prepare("DELETE FROM meta WHERE k LIKE 'pin:%' AND CAST(v AS INTEGER) < ?").bind(now - 3 * 86400_000).run();
  await env.DB.prepare("DELETE FROM meta WHERE k LIKE 'aero:%' AND substr(k, 6) NOT IN (SELECT id FROM flights)").run();
  await setMeta(env, "lastCron", JSON.stringify({ at: iso(now), checked: results?.length ?? 0, refreshed, errors }));
  return { checked: results?.length ?? 0, refreshed, errors };
}


// ───────────────────────── FlightAware ─────────────────────────

type AeroResult = { kind: "ok"; flight: Flight; state: AeroState } | { kind: "same" } | { kind: "fallback"; why: string };

async function getAeroState(env: Env, id: string): Promise<AeroState> {
  const r = await env.DB.prepare("SELECT v FROM meta WHERE k = ?").bind(`aero:${id}`).first();
  try { return r ? JSON.parse(r.v) : {}; } catch { return {}; }
}

/**
 * 用 FlightAware 刷新一班：
 * - 起飞前 40 小时以外：查时刻表确认航班还在、时间没变（$0.02）；没变就什么都不改，变了 / 查不到才让飞常准来确认
 * - 40 小时以内：查航班状态（$0.005），飞行中再查一次位置（$0.01）
 */
async function viaAero(env: Env, old: Flight, st: AeroState, now: number): Promise<AeroResult> {
  const api = new AeroAPI(env.AEROAPI_KEY!);
  const planned = old.departure.planned ?? best(old.departure);
  const win = flightsWindow(planned, now);
  if (!win) {
    const parts = splitFlightNo(old.flightNo);
    const t = Date.parse(planned ?? "");
    if (!parts || !Number.isFinite(t)) return { kind: "same" };
    if (!(await aeroSpend(env, AERO_PRICE.schedules, true))) return { kind: "same" };   // 额度留给临近起飞的航班
    try {
      const r = await api.schedules(iso(t - 6 * 3600_000), iso(t + 6 * 3600_000), parts[0], parts[1]);
      if (r.pages > 1) await aeroSpend(env, AERO_PRICE.schedules * (r.pages - 1), false, true);
      return scheduleUnchanged(r.flights, old.origin.code, planned) ? { kind: "same" } : { kind: "fallback", why: "时刻表里找不到或时间变了" };
    } catch (e: any) {
      console.log(`${old.flightNo} FlightAware 时刻表查询失败：${e?.message ?? e}`);
      return { kind: "same" };   // 远期查不到就下次再说，不为这个花飞常准的钱
    }
  }
  if (!(await aeroSpend(env, AERO_PRICE.flights, false))) return { kind: "fallback", why: "本月 FlightAware 预算用完" };
  try {
    const r = await api.flights(old.flightNo, win.start, win.end);
    if (r.pages > 1) await aeroSpend(env, AERO_PRICE.flights * (r.pages - 1), false, true);
    const a = pickFlight(r.flights, old.origin.code, planned);
    if (!a) return { kind: "fallback", why: "FlightAware 查不到这一班" };
    const { flight, state } = mergeAero(old, a, st, now);
    if (flight.phase === "departed" && state.faId && await aeroSpend(env, AERO_PRICE.position, false)) {
      const p = aeroPosition(await api.position(state.faId).catch(() => undefined));
      if (p) flight.position = p;
    }
    return { kind: "ok", flight, state };
  } catch (e: any) {
    return { kind: "fallback", why: String(e?.message ?? e) };
  }
}

const aeroMonthKey = (ms: number) => `aero$:${new Date(ms).toISOString().slice(0, 7)}`;

/**
 * FlightAware 按金额计费：记在 meta（单位 0.001 美元），超出每月预算就不再调用（默认 $4.5，免费额度 $5 以内）。
 * 远期检查只用到预算减 $1，留给临近起飞的航班。force 用于记已经发生的额外分页费用
 */
async function aeroSpend(env: Env, usd: number, lowPriority: boolean, force = false): Promise<boolean> {
  const cap = Math.round(Number(env.AEROAPI_MONTHLY_BUDGET ?? 4.5) * 1000) - (lowPriority ? 1000 : 0);
  const cost = Math.round(usd * 1000);
  const row = await env.DB.prepare(
    `INSERT INTO meta (k, v) VALUES (?, ?) ON CONFLICT(k) DO UPDATE SET v = CAST(v AS INTEGER) + ?
     WHERE ? OR CAST(v AS INTEGER) + ? <= ? RETURNING v`,
  ).bind(aeroMonthKey(Date.now()), String(cost), cost, force ? 1 : 0, cost, cap).first();
  return !!row && (force || Number(row.v) <= cap);
}

// ───────────────────────── 落地摘要 ─────────────────────────


/** 关注列表里从这个机场出发、24 小时内起飞的下一班 */
async function nextWatchedFrom(env: Env, f: Flight): Promise<Flight | undefined> {
  const arr = Date.parse(best(f.arrival) ?? "") || Date.now();
  const { results } = await env.DB.prepare("SELECT data FROM flights WHERE dep = ? AND id != ?").bind(f.destination.code, f.id ?? "").all();
  return (results ?? []).map((r: any) => JSON.parse(r.data) as Flight)
    .filter(n => { const d = Date.parse(best(n.departure) ?? ""); return d > arr && d - arr < 86400_000; })
    .sort((a, b) => Date.parse(best(a.departure)!) - Date.parse(best(b.departure)!))[0];
}

// ───────────────────────── 变化检测 ─────────────────────────

export function diff(o: Flight, n: Flight): { title: string; body: string }[] {
  const out: { title: string; body: string }[] = [];
  const no = n.flightNo;
  const tz = n.origin.timeZoneID ?? "Asia/Shanghai";
  const changed = (a?: string, b?: string) => !!b && (a ?? "") !== b;
  if (o.phase !== n.phase) {
    let body = `${PHASE_LABEL[o.phase]} → ${PHASE_LABEL[n.phase]}`;
    const d = delayMinutes(n.departure);
    if (n.phase === "delayed" && d && d > 0) body += `，预计晚 ${d} 分钟`;
    out.push({ title: `${no} ${PHASE_LABEL[n.phase]}`, body });
  }
  if (changed(o.boardingGate, n.boardingGate)) {
    out.push({ title: `${no} 登机口${o.boardingGate ? "变更" : "公布"}`, body: o.boardingGate ? `${o.boardingGate} → ${n.boardingGate}` : `登机口 ${n.boardingGate}` });
  }
  if (changed(o.checkInCounters, n.checkInCounters)) out.push({ title: `${no} 值机柜台`, body: n.checkInCounters! });
  if (changed(o.baggageClaim, n.baggageClaim)) out.push({ title: `${no} 行李转盘`, body: `转盘 ${n.baggageClaim}` });
  if (changed(o.extra?.delayReason, n.extra?.delayReason)) out.push({ title: `${no} 延误原因`, body: n.extra!.delayReason! });
  const a = o.departure.estimated, b = n.departure.estimated;
  if (a && b && Math.abs(Date.parse(b) - Date.parse(a)) >= 600_000 && o.phase === n.phase) {
    out.push({ title: `${no} 预计起飞时间变化`, body: `${hm(a, tz)} → ${hm(b, tz)}` });
  }
  if (o.previous && n.previous && o.previous.phase !== n.previous.phase
      && ["departed", "arrived", "delayed", "cancelled"].includes(n.previous.phase)) {
    out.push({ title: `${no} 前序航班${PHASE_LABEL[n.previous.phase]}`, body: `${n.previous.flightNo} ${n.previous.origin.code}→${n.previous.destination.code}` });
  }
  return out;
}

// ───────────────────────── 邮件导入 ─────────────────────────

async function listMail(env: Env): Promise<MailFlight[]> {
  const { results } = await env.DB.prepare("SELECT data FROM mail_pending ORDER BY created_at").all();
  return (results ?? []).map((r: any) => JSON.parse(r.data));
}

/** 一次提交里最多自动关注几班（每班查一次飞常准 ¥0.5），多出来的放进待确认 */
const AUTO_WATCH_MAX = 5;

/**
 * Gmail 脚本 / 安卓短信导入提交找到的航班：
 * - 默认直接关注（AUTO_WATCH="false" 时改回等确认），推送"已自动关注"
 * - 飞常准查不到、额度用完或超过单次上限 → 退回待确认列表
 * - 已关注 / 处理过（含你取消关注过的）/ 已经过去的航班跳过
 */
async function receiveMail(env: Env, flights: any[]): Promise<{ added: number; watched: number }> {
  const auto = env.AUTO_WATCH !== "false";
  const yesterday = localDate(iso(Date.now() - 86_400_000), "Asia/Shanghai");
  let added = 0;
  let watchedNow = 0;
  for (const raw of flights.slice(0, 50)) {
    const flightNo = normNo(String(raw.flightNo ?? ""));
    const date = String(raw.date ?? "");
    if (!/^[A-Z0-9]{2}\d{1,4}$/.test(flightNo) || !/^\d{4}-\d{2}-\d{2}$/.test(date) || date < yesterday) continue;
    const id = `${flightNo}_${date}`;
    const seen = await env.DB.prepare("SELECT 1 FROM mail_seen WHERE id = ?").bind(id).first();
    const watched = await env.DB.prepare("SELECT 1 FROM flights WHERE flight_no = ? AND date = ?").bind(flightNo, date).first();
    if (seen || watched) continue;
    const mf: MailFlight = { id, flightNo, date };
    for (const k of ["dep", "arr", "subject", "from", "receivedAt", "source"] as const) if (raw[k]) mf[k] = String(raw[k]).slice(0, 160);
    const where = mf.source === "sms" ? "短信" : "邮件";

    if (auto && watchedNow < AUTO_WATCH_MAX) {
      try {
        const w = await addFlight(env, flightNo, date, mf.dep);
        await env.DB.prepare("INSERT OR REPLACE INTO mail_seen (id, at) VALUES (?, ?)").bind(id, Date.now()).run();
        watchedNow++;
        const f = w.flight;
        const dep = f.departure.planned ? ` ${hm(f.departure.planned, f.origin.timeZoneID || "Asia/Shanghai")} 起飞` : "";
        await push(env, `已自动关注 ${flightNo}`,
          `${where}里发现：${date} ${f.origin.city ?? f.origin.code}→${f.destination.city ?? f.destination.code}${dep}`,
          3, { type: "added", flightId: f.id });
        continue;
      } catch { /* 查不到或额度用完：退回待确认 */ }
    }

    const r = await env.DB.prepare("INSERT OR IGNORE INTO mail_pending (id, data, created_at) VALUES (?, ?, ?)")
      .bind(id, JSON.stringify(mf), Date.now()).run();
    if (r.meta?.changes) {
      added++;
      const route = mf.dep && mf.arr ? ` ${mf.dep}→${mf.arr}` : "";
      await push(env, `${where}里发现航班 ${flightNo}`, `${date}${route}\n在 FlightDesk 里确认关注`, 3, { type: "mail", mailId: id });
    }
  }
  return { added: added + watchedNow, watched: watchedNow };
}

async function resolveMail(env: Env, id: string, accept: boolean): Promise<{ ok: true; watched?: Watched }> {
  const row = await env.DB.prepare("SELECT data FROM mail_pending WHERE id = ?").bind(id).first();
  if (!row) throw new HttpError(404, "待确认列表里没有这个航班");
  const mf: MailFlight = JSON.parse(row.data);
  const watched = accept ? await addFlight(env, mf.flightNo, mf.date, mf.dep) : undefined;
  await env.DB.batch([
    env.DB.prepare("DELETE FROM mail_pending WHERE id = ?").bind(id),
    env.DB.prepare("INSERT OR REPLACE INTO mail_seen (id, at) VALUES (?, ?)").bind(id, Date.now()),
  ]);
  return { ok: true, watched };
}

// ───────────────────────── 天气（Open-Meteo，免费；每个机场 3 小时缓存一次） ─────────────────────────

async function weather(env: Env, airport: string, place?: Place): Promise<WeatherDay[]> {
  if (!/^[A-Z]{3}$/.test(airport)) throw new HttpError(400, "airport 需要三字码");
  const p = place ?? airportPlace(airport);
  if (!p) throw new HttpError(404, `内置机场表里没有 ${airport} 的坐标，暂时查不了天气`);
  const key = `om:${airport}:${Math.floor(Date.now() / (3 * 3600_000))}`;
  const hit = await env.DB.prepare("SELECT data FROM weather_cache WHERE key = ?").bind(key).first();
  if (hit) return JSON.parse(hit.data);
  const days = await fetchForecast(p).catch((e: any) => { throw new HttpError(502, `天气服务暂时不可用：${e?.message ?? e}`); });
  await env.DB.prepare("INSERT OR REPLACE INTO weather_cache (key, data, at) VALUES (?, ?, ?)").bind(key, JSON.stringify(days), Date.now()).run();
  await env.DB.prepare("DELETE FROM weather_cache WHERE at < ?").bind(Date.now() - 3 * 86400_000).run();
  return days;
}

// ───────────────────────── 额度 / 推送 / 工具 ─────────────────────────

function vf(env: Env) {
  if (!env.VARIFLIGHT_KEY) throw new HttpError(503, "云端还没有配置飞常准 API key");
  return new VariFlight(env.VARIFLIGHT_KEY, env.VARIFLIGHT_URL || "https://mcp.variflight.com/api/v1/mcp/data");
}

/** 每次调用飞常准前计数；超过每日上限直接拒绝，防止烧额度 */
async function withBudget<T>(env: Env, fn: () => Promise<T>): Promise<T> {
  const limit = Number(env.DAILY_CALL_LIMIT ?? 150);
  const key = `calls:${shanghaiDate(Date.now())}`;
  const row = await env.DB.prepare(
    "INSERT INTO meta (k, v) VALUES (?, '1') ON CONFLICT(k) DO UPDATE SET v = CAST(v AS INTEGER) + 1 RETURNING v",
  ).bind(key).first();
  if (Number(row?.v ?? 0) > limit) throw new HttpError(429, `今天已调用飞常准 ${limit} 次，达到上限`);
  return fn();
}

async function status(env: Env) {
  const calls = await env.DB.prepare("SELECT v FROM meta WHERE k = ?").bind(`calls:${shanghaiDate(Date.now())}`).first();
  const cron = await env.DB.prepare("SELECT v FROM meta WHERE k = 'lastCron'").first();
  const n = await env.DB.prepare("SELECT COUNT(*) AS n FROM flights").first();
  return {
    hasVariFlightKey: !!env.VARIFLIGHT_KEY,
    pushEnabled: !!env.NTFY_TOPIC || !!parseServiceAccount(env.FCM_SERVICE_ACCOUNT),
    ntfyEnabled: !!env.NTFY_TOPIC,
    fcmEnabled: !!parseServiceAccount(env.FCM_SERVICE_ACCOUNT),
    serviceAccount: parseServiceAccount(env.FCM_SERVICE_ACCOUNT)?.client_email,
    appUpdates: !!env.APP_DRIVE_FOLDER && !!parseServiceAccount(env.FCM_SERVICE_ACCOUNT),
    devices: Number((await env.DB.prepare("SELECT COUNT(*) AS n FROM devices").first().catch(() => null))?.n ?? 0),
    callsToday: Number(calls?.v ?? 0),
    flightAware: !!env.AEROAPI_KEY,
    flightAwareSpentThisMonth: Number((await env.DB.prepare("SELECT v FROM meta WHERE k = ?").bind(aeroMonthKey(Date.now())).first())?.v ?? 0) / 1000,
    flightAwareMonthlyBudget: Number(env.AEROAPI_MONTHLY_BUDGET ?? 4.5),
    dailyCallLimit: Number(env.DAILY_CALL_LIMIT ?? 150),
    pollMinutes: Number(env.POLL_MINUTES ?? 10),
    watchedCount: Number(n?.n ?? 0),
    lastCron: cron ? JSON.parse(cron.v) : null,
  };
}

/** 推送：ntfy 和 FCM（安卓 app）两条通道并行，任意一条成功就算发出 */
async function push(env: Env, title: string, message: string, priority = 4,
                    data: FcmMessage["data"] = {}): Promise<boolean> {
  const [ntfy, fcm] = await Promise.all([
    pushNtfy(env, title, message, priority),
    pushFcm(env, { title, body: message, data }),
  ]);
  await setMeta(env, "lastPush", JSON.stringify({ at: iso(Date.now()), ntfy, fcm })).catch(() => {});
  return ntfy || fcm > 0;
}

async function pushNtfy(env: Env, title: string, message: string, priority: number): Promise<boolean> {
  if (!env.NTFY_TOPIC) return false;
  const r = await fetch(env.NTFY_SERVER || "https://ntfy.sh", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ topic: env.NTFY_TOPIC, title, message, priority, tags: ["airplane"] }),
  }).catch(() => undefined);
  return !!r?.ok;
}

/** 发给所有已注册的安卓设备，返回成功的设备数；失效的 token 自动删除 */
async function pushFcm(env: Env, msg: FcmMessage): Promise<number> {
  const sa = parseServiceAccount(env.FCM_SERVICE_ACCOUNT);
  if (!sa) return 0;
  const { results } = await env.DB.prepare("SELECT token FROM devices").all().catch(() => ({ results: [] }));
  if (!results?.length) return 0;
  let bearer: string;
  try {
    bearer = await accessToken(sa, {
      get: async () => {
        const r = await env.DB.prepare("SELECT v FROM meta WHERE k = 'fcmAccessToken'").first();
        return r ? JSON.parse(r.v) : undefined;
      },
      set: v => setMeta(env, "fcmAccessToken", JSON.stringify(v)),
    });
  } catch (e: any) {
    await setMeta(env, "fcmError", JSON.stringify({ at: iso(Date.now()), error: String(e?.message ?? e) }));
    return 0;
  }
  let ok = 0;
  for (const r of results) {
    const res = await sendToDevice(sa, bearer, r.token, msg);
    if (res === "ok") ok++;
    if (res === "unregistered") await env.DB.prepare("DELETE FROM devices WHERE token = ?").bind(r.token).run();
  }
  return ok;
}

// ───────────────────────── 安卓自动更新（Google Drive） ─────────────────────────

async function driveToken(env: Env): Promise<string> {
  const sa = parseServiceAccount(env.FCM_SERVICE_ACCOUNT);
  if (!sa) throw new HttpError(503, "云端没有配置服务账号，没法读 Google Drive");
  if (!env.APP_DRIVE_FOLDER) throw new HttpError(503, "云端没有配置安装包文件夹（APP_DRIVE_FOLDER）");
  return accessToken(sa, {
    get: async () => {
      const r = await env.DB.prepare("SELECT v FROM meta WHERE k = 'driveAccessToken'").first();
      return r ? JSON.parse(r.v) : undefined;
    },
    set: v => setMeta(env, "driveAccessToken", JSON.stringify(v)),
  }, fetch, DRIVE_SCOPE);
}

/** 最新版信息；文件夹列表缓存 10 分钟，省 Drive 配额 */
async function latestApp(env: Env, fresh = false): Promise<ApkRelease> {
  if (!fresh) {
    const r = await env.DB.prepare("SELECT v FROM meta WHERE k = 'appLatest'").first().catch(() => null);
    const hit = r ? JSON.parse(r.v) : undefined;
    if (hit && Date.now() - hit.at < 10 * 60_000) return hit.release;
  }
  const files = await listFolder(await driveToken(env), env.APP_DRIVE_FOLDER!);
  const release = pickLatest(files);
  if (!release) throw new HttpError(404, "安装包文件夹里没有 FlightDesk-v<版本号>-<版本名>.apk");
  await setMeta(env, "appLatest", JSON.stringify({ at: Date.now(), release }));
  return release;
}

async function appApk(env: Env, versionCode: number): Promise<Response> {
  let rel = await latestApp(env);
  if (Number.isFinite(versionCode) && versionCode !== rel.versionCode) rel = await latestApp(env, true);
  if (Number.isFinite(versionCode) && versionCode !== rel.versionCode) throw new HttpError(404, `没有找到版本 ${versionCode}`);
  const r = await downloadFile(await driveToken(env), rel.id);
  if (!r.ok || !r.body) throw new HttpError(502, `从 Google Drive 下载失败 ${r.status}`);
  const headers: Record<string, string> = {
    "Content-Type": "application/vnd.android.package-archive",
    "Content-Disposition": `attachment; filename="${rel.name}"`,
    "Cache-Control": "no-store",
  };
  const len = r.headers.get("Content-Length");
  if (len) headers["Content-Length"] = len;
  return new Response(r.body, { headers });
}

async function lastPushChannels(env: Env) {
  const r = await env.DB.prepare("SELECT v FROM meta WHERE k = 'lastPush'").first();
  return r ? JSON.parse(r.v) : null;
}

// ───────────────────────── 安卓设备（FCM token） ─────────────────────────

async function registerDevice(env: Env, b: any): Promise<{ ok: true; devices: number }> {
  const token = String(b?.token ?? "");
  if (token.length < 20 || token.length > 4096 || /\s/.test(token)) throw new HttpError(400, "token 格式不对");
  const name = String(b?.name ?? "").slice(0, 80);
  const platform = String(b?.platform ?? "android").slice(0, 20);
  const now = Date.now();
  await env.DB.prepare(
    `INSERT INTO devices (token, platform, name, created_at, last_seen) VALUES (?, ?, ?, ?, ?)
     ON CONFLICT(token) DO UPDATE SET name = excluded.name, last_seen = excluded.last_seen`,
  ).bind(token, platform, name, now, now).run();
  // 同一台设备换了 token（重装、清数据）时，旧 token 会在下次推送时被 FCM 判定失效并删除
  const n = await env.DB.prepare("SELECT COUNT(*) AS n FROM devices").first();
  return { ok: true, devices: Number(n?.n ?? 0) };
}

async function listDevices(env: Env) {
  const { results } = await env.DB.prepare("SELECT token, platform, name, created_at, last_seen FROM devices ORDER BY last_seen DESC").all();
  // token 只显示首尾，避免在日志 / 截图里泄露完整值
  return (results ?? []).map((r: any) => ({
    token: `${String(r.token).slice(0, 8)}…${String(r.token).slice(-6)}`,
    platform: r.platform, name: r.name, createdAt: iso(r.created_at), lastSeen: iso(r.last_seen),
  }));
}

async function setMeta(env: Env, k: string, v: string) {
  await env.DB.prepare("INSERT OR REPLACE INTO meta (k, v) VALUES (?, ?)").bind(k, v).run();
}

const normNo = (s: string) => s.toUpperCase().replace(/\s+/g, "");

function needDate(s: string | null): string {
  if (!s || !/^\d{4}-\d{2}-\d{2}$/.test(s)) throw new HttpError(400, "date 需要 YYYY-MM-DD");
  return s;
}

const shanghaiDate = (ms: number) =>
  new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Shanghai", year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(ms));

const json = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json; charset=utf-8" } });
