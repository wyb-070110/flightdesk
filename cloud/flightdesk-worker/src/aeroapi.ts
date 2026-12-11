// FlightAware AeroAPI（Personal 套餐每月 $5 免费额度）：负责日常刷新——状态、延误、起降时间、飞行中位置。
// 登机口 / 值机柜台 / 行李转盘 / 前序航班这些细节仍交给飞常准，只在真正需要时调用（见 schedule.ts needVariflight）。
// 价格（2026-12 官网）：/flights/{ident} $0.005、/flights/{id}/position $0.010、/schedules $0.020，按"结果集"（15 条）计费。
import { iso, type Flight, type Phase, type Times, type TrackPoint } from "./variflight.ts";

export const AERO_PRICE = { flights: 0.005, position: 0.01, schedules: 0.02 } as const;

export class AeroAPIError extends Error {
  readonly status: number;
  constructor(message: string, status = 502) { super(message); this.status = status; }
}

export interface AeroAirport { code?: string; code_iata?: string; code_icao?: string; timezone?: string }
export interface AeroFlight {
  ident?: string; ident_iata?: string; fa_flight_id?: string;
  origin?: AeroAirport | null; destination?: AeroAirport | null;
  cancelled?: boolean; diverted?: boolean; status?: string;
  departure_delay?: number | null; arrival_delay?: number | null;
  gate_origin?: string | null; gate_destination?: string | null;
  terminal_origin?: string | null; terminal_destination?: string | null; baggage_claim?: string | null;
  aircraft_type?: string | null; registration?: string | null;
  scheduled_out?: string | null; estimated_out?: string | null; actual_out?: string | null;
  scheduled_off?: string | null; estimated_off?: string | null; actual_off?: string | null;
  scheduled_on?: string | null; estimated_on?: string | null; actual_on?: string | null;
  scheduled_in?: string | null; estimated_in?: string | null; actual_in?: string | null;
}
export interface AeroSchedule { ident_iata?: string; origin_iata?: string; destination_iata?: string; scheduled_out?: string; scheduled_in?: string }
export interface AeroPosition { latitude?: number; longitude?: number; altitude?: number; groundspeed?: number; heading?: number; timestamp?: string }

/** 每个航班在 AeroAPI 这边上一次看到的值。只有 AeroAPI 自己的读数变了才覆盖，避免和飞常准来回打架、重复推送 */
export interface AeroState {
  faId?: string;
  estOut?: string; estIn?: string; gate?: string; terminal?: string; arrTerminal?: string; baggage?: string;
  delayed?: boolean;
  lastVf?: number;     // 上次调用飞常准的时间（ms）
}

export class AeroAPI {
  private key: string;
  private base: string;
  constructor(key: string, base = "https://aeroapi.flightaware.com/aeroapi") { this.key = key; this.base = base; }

  /** 按航班号查（只能查到 10 天前到 2 天后）。返回航班列表和计费页数 */
  async flights(ident: string, start: string, end: string): Promise<{ flights: AeroFlight[]; pages: number }> {
    const q = new URLSearchParams({ ident_type: "designator", start, end, max_pages: "1" });
    const j = await this.get(`/flights/${encodeURIComponent(ident)}?${q}`);
    return { flights: Array.isArray(j.flights) ? j.flights : [], pages: Number(j.num_pages) || 1 };
  }

  /** 远期航班时刻（最远 1 年）；用来在起飞前几周确认航班还在、时间没改 */
  async schedules(start: string, end: string, airline: string, flightNumber: string): Promise<{ flights: AeroSchedule[]; pages: number }> {
    const q = new URLSearchParams({ airline, flight_number: flightNumber, max_pages: "1" });
    const j = await this.get(`/schedules/${start}/${end}?${q}`);
    return { flights: Array.isArray(j.scheduled) ? j.scheduled : [], pages: Number(j.num_pages) || 1 };
  }

  async position(faId: string): Promise<AeroPosition | undefined> {
    const j = await this.get(`/flights/${encodeURIComponent(faId)}/position`);
    return j?.last_position ?? undefined;
  }

  private async get(path: string): Promise<any> {
    const resp = await fetch(this.base + path, { headers: { "x-apikey": this.key, Accept: "application/json" } });
    const text = await resp.text();
    let j: any;
    try { j = JSON.parse(text); } catch { j = undefined; }
    if (!resp.ok) throw new AeroAPIError(`FlightAware ${resp.status}：${j?.title ?? j?.detail ?? text.slice(0, 160)}`, resp.status);
    if (j === undefined) throw new AeroAPIError("FlightAware 返回的不是 JSON");
    return j;
  }
}

// ───────── 纯函数（方便测试） ─────────

const ms = (s?: string | null) => (s ? Date.parse(s) : NaN);
const norm = (s?: string | null) => { const t = ms(s); return Number.isFinite(t) ? iso(t) : undefined; };
const val = (s?: string | null) => (s && s.trim() ? s.trim() : undefined);

/** "MU5104" → ["MU", "5104"]；"9C8888" 这种数字开头的航司代码也能拆 */
export function splitFlightNo(no: string): [string, string] | undefined {
  const m = /^([A-Z0-9]{2})(\d{1,4})[A-Z]?$/.exec(no.toUpperCase());
  return m ? [m[1], String(Number(m[2]))] : undefined;
}

/** 在 /flights 的结果里挑出这一班：同一出发机场、计划起飞时间离得最近（12 小时内） */
export function pickFlight(list: AeroFlight[], originIata: string, plannedDep?: string): AeroFlight | undefined {
  const t = ms(plannedDep);
  const cands = list
    .filter(a => (a.origin?.code_iata ?? a.origin?.code) === originIata)
    .map(a => ({ a, d: Number.isFinite(t) ? Math.abs(ms(a.scheduled_out ?? a.scheduled_off) - t) : 0 }))
    .filter(x => Number.isFinite(x.d) && x.d <= 12 * 3600_000)
    .sort((x, y) => x.d - y.d);
  return cands[0]?.a;
}

/** 远期检查：时刻表里还有这一班、计划时间差不到 5 分钟 → 没变化（不用花飞常准的钱） */
export function scheduleUnchanged(list: AeroSchedule[], originIata: string, plannedDep?: string): boolean {
  const t = ms(plannedDep);
  if (!Number.isFinite(t)) return false;
  return list.some(s => s.origin_iata === originIata && Math.abs(ms(s.scheduled_out) - t) < 5 * 60_000);
}

/** 这一刻该用哪个查询窗口：/flights 只能查到 2 天后，再远就只能查时刻表 */
export function flightsWindow(plannedDep: string | undefined, now: number): { start: string; end: string } | undefined {
  const t = ms(plannedDep);
  if (!Number.isFinite(t)) return;
  const end = Math.min(t + 12 * 3600_000, now + 47 * 3600_000);
  const start = Math.max(t - 12 * 3600_000, now - 9 * 86400_000);
  if (t > now + 40 * 3600_000 || end <= start) return;
  return { start: iso(start), end: iso(end) };
}

/** 新读数和 AeroAPI 上次的读数比：变了才采用，没变就保留现有值（可能来自飞常准，更准） */
function adopt(current: string | undefined, prev: string | undefined, next: string | undefined, isTime = false): string | undefined {
  if (next === undefined) return current;
  if (current === undefined) return next;
  const same = isTime ? prev !== undefined && Math.abs(ms(prev) - ms(next)) < 5 * 60_000 : prev === next;
  return same ? current : next;
}

const STATUS_TEXT: Partial<Record<Phase, string>> = {
  scheduled: "计划", delayed: "延误", departed: "起飞", arrived: "到达", cancelled: "取消", diverted: "备降",
};

/** 把 AeroAPI 的读数合并进现有航班（保留飞常准独有的值机柜台、前序航班、附加信息等） */
export function mergeAero(old: Flight, a: AeroFlight, st: AeroState, now: number): { flight: Flight; state: AeroState } {
  const f: Flight = structuredClone(old);
  const estOut = norm(a.estimated_out ?? a.estimated_off);
  const estIn = norm(a.estimated_on ?? a.estimated_in);
  const depActual = norm(a.actual_off);
  const arrActual = norm(a.actual_on ?? a.actual_in);
  const plannedOut = norm(a.scheduled_out ?? a.scheduled_off);
  const plannedIn = norm(a.scheduled_in ?? a.scheduled_on);

  const dep: Times = { ...f.departure }, arr: Times = { ...f.arrival };
  // 计划时间：航司改了时刻（差 5 分钟以上）才改
  if (plannedOut && (!dep.planned || Math.abs(ms(dep.planned) - ms(plannedOut)) >= 5 * 60_000)) dep.planned = plannedOut;
  if (plannedIn && (!arr.planned || Math.abs(ms(arr.planned) - ms(plannedIn)) >= 5 * 60_000)) arr.planned = plannedIn;
  dep.estimated = adopt(dep.estimated, st.estOut, estOut, true);
  arr.estimated = adopt(arr.estimated, st.estIn, estIn, true);
  if (depActual && !dep.actual) dep.actual = depActual;
  if (arrActual && !arr.actual) arr.actual = arrActual;
  f.departure = clean(dep); f.arrival = clean(arr);

  f.boardingGate = adopt(f.boardingGate, st.gate, val(a.gate_origin));
  f.baggageClaim = adopt(f.baggageClaim, st.baggage, val(a.baggage_claim));
  if (f.origin) f.origin = clean({ ...f.origin, terminal: adopt(f.origin.terminal, st.terminal, val(a.terminal_origin)) });
  if (f.destination) f.destination = clean({ ...f.destination, terminal: adopt(f.destination.terminal, st.arrTerminal, val(a.terminal_destination)) });
  if (!f.registration && val(a.registration)) f.registration = val(a.registration);

  // 状态：只按强信号前进；"延误"只在 AeroAPI 自己说过延误时才撤销，免得和飞常准的判断来回跳
  const delay = a.departure_delay ?? undefined;
  const isDelayed = delay !== undefined && delay >= 15 * 60;
  let phase: Phase = f.phase;
  if (a.cancelled) phase = "cancelled";
  else if (a.diverted) phase = "diverted";
  else if (arrActual) phase = "arrived";
  else if (depActual) { if (phase !== "arrived") phase = "departed"; }
  else if (isDelayed && (phase === "scheduled" || phase === "unknown")) phase = "delayed";
  else if (!isDelayed && delay !== undefined && delay < 5 * 60 && phase === "delayed" && st.delayed) phase = "scheduled";
  if (phase !== f.phase) f.statusText = STATUS_TEXT[phase] ?? f.statusText;
  f.phase = phase;
  f.lastUpdated = iso(now);

  const state: AeroState = {
    ...st, faId: a.fa_flight_id ?? st.faId, estOut: estOut ?? st.estOut, estIn: estIn ?? st.estIn,
    gate: val(a.gate_origin) ?? st.gate, terminal: val(a.terminal_origin) ?? st.terminal,
    arrTerminal: val(a.terminal_destination) ?? st.arrTerminal, baggage: val(a.baggage_claim) ?? st.baggage,
    delayed: delay !== undefined ? isDelayed : st.delayed,
  };
  return { flight: f, state };
}

export function aeroPosition(p: AeroPosition | undefined): TrackPoint | undefined {
  if (!p || typeof p.latitude !== "number" || typeof p.longitude !== "number") return;
  return clean({
    time: norm(p.timestamp) ?? iso(Date.now()),
    latitude: p.latitude, longitude: p.longitude,
    altitudeMeters: typeof p.altitude === "number" ? Math.round(p.altitude * 100 * 0.3048) : undefined,
    speedKmh: typeof p.groundspeed === "number" ? Math.round(p.groundspeed * 1.852) : undefined,
    heading: typeof p.heading === "number" ? p.heading : undefined,
  });
}

function clean<T extends object>(o: T): T {
  for (const k of Object.keys(o) as (keyof T)[]) if (o[k] === undefined) delete o[k];
  return o;
}
