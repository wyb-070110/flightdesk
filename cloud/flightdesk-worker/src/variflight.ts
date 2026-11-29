// 飞常准数据源 + 解析。逻辑移植自 Mac 版 VariFlightProvider.swift，输出 JSON 与 Swift 的 Flight Codable 一致
// （日期一律 ISO8601、不带毫秒，Mac 端用 .iso8601 解码）。
import { AIRPORTS } from "./airports.ts";

export type Phase = "scheduled" | "checkIn" | "boarding" | "boardingClosed" | "departed" | "arrived"
  | "delayed" | "cancelled" | "diverted" | "returned" | "unknown";

export interface Times { planned?: string; estimated?: string; actual?: string }
export interface AirportRef { code: string; name?: string; city?: string; terminal?: string; timeZoneID?: string; latitude?: number; longitude?: number }
export interface TrackPoint { time: string; latitude: number; longitude: number; altitudeMeters?: number; speedKmh?: number; heading?: number }
export interface PreviousFlight { flightNo: string; origin: AirportRef; destination: AirportRef; phase: Phase; departure: Times; arrival: Times }
export interface Flight {
  id: string;
  flightNo: string; date: string; airline?: string; aircraftType?: string; registration?: string;
  origin: AirportRef; destination: AirportRef; departure: Times; arrival: Times;
  phase: Phase; statusText?: string; checkInCounters?: string; boardingGate?: string; baggageClaim?: string;
  onTimeRate?: string; shareCodes: string[]; previous?: PreviousFlight; position?: TrackPoint;
  lastUpdated: string; isDemo: boolean; raw: Record<string, string>;
  extra?: FlightExtra;
}

/** 飞常准返回的附加信息（字段名按 2026-11-28 实测的真实返回整理；都可能为空） */
export interface AirportWeather { summary: string; tempHigh?: string; tempLow?: string }
export interface FlightExtra {
  aircraftName?: string;        // generic：Airbus A321-251N neo
  aircraftAgeYears?: number;    // FlightYear：机龄（年）
  distanceKm?: number;          // distance
  durationMinutes?: number;     // FlightDuration
  checkInClose?: string;        // LastCheckinTime：值机截止（ISO）
  boardingStart?: string;       // EstimateBoardingStartTime（ISO）
  boardingEnd?: string;         // EstimateBoardingEndTime（ISO）
  premiumCheckIn?: string;      // 头等舱 / 公务舱值机柜台
  entrance?: string;            // CheckDoor：建议进入的门
  departureStand?: string;      // DepStandGate：出发机位
  arrivalStand?: string;        // ArrStandGate：到达机位
  departureBridge?: string;     // bridge：廊桥 / 远机位
  arrivalBridge?: string;       // arr_bridge
  delayReason?: string;         // DelayReason
  stopover?: string;            // 经停城市
  departureWeather?: AirportWeather;
  arrivalWeather?: AirportWeather;
  airlinePhone?: string;
  departureAirportPhone?: string;
  arrivalAirportPhone?: string;
  gateOut?: string;             // FlightOutgateTime：撤轮挡（ISO）
  gateIn?: string;              // FlightIngateTime：上轮挡（ISO）
  exitTime?: string;            // FastestExitTime：预计最快出站（ISO）
  cancelTime?: string;          // FlightCancelTime（ISO）
}
export interface WeatherDay { date: string; summary: string; tempLow?: string; tempHigh?: string }

export const flightId = (f: { flightNo: string; date: string; origin: { code: string } }) =>
  `${f.flightNo}-${f.date}-${f.origin.code}`;

export class VariFlightError extends Error {
  readonly status: number;
  constructor(message: string, status = 502) { super(message); this.status = status; }
}

// ───────── 请求 ─────────

export class VariFlight {
  private key: string;
  private url: string;
  constructor(key: string, url: string) { this.key = key; this.url = url; }

  async flightsByNumber(fnum: string, date: string): Promise<Flight[]> {
    const json = await this.call("flight", { fnum, date });
    return items(json).map(d => parseFlight(d, date)).filter((f): f is Flight => !!f);
  }

  /** 按航线查直飞：每一端可以是城市（查该城市所有机场）或单个机场；只查一次，不再"机场查不到再按城市查"白花一次钱 */
  async flightsByRoute(from: { code: string; city: boolean }, to: { code: string; city: boolean }, date: string): Promise<Flight[]> {
    const params: Record<string, string> = { date };
    params[from.city ? "depcity" : "dep"] = from.code;
    params[to.city ? "arrcity" : "arr"] = to.code;
    return items(await this.call("flights", params)).map(d => parseFlight(d, date)).filter(Boolean) as Flight[];
  }

  async position(registration: string): Promise<TrackPoint | undefined> {
    const json = await this.call("realtimeLocation", { anum: registration.replace(/-/g, "") });
    const d = items(json)[0];
    return d ? parsePosition(flatten(d)) : undefined;
  }

  async weather(airport: string): Promise<WeatherDay[]> {
    const json = await this.call("futureAirportWeather", { code: airport, type: "1" });
    return items(json).map((raw, i) => {
      const d = flatten(raw);
      return {
        date: first(d, ["date", "Date", "forecastDate", "day", "time"]) ?? `第 ${i + 1} 天`,
        summary: first(d, ["weather", "Weather", "text", "desc", "dayWeather", "weatherDesc", "condition"])
          ?? Object.entries(d).filter(([, v]) => v).slice(0, 3).map(([k, v]) => `${k}=${v}`).join(" "),
        tempLow: first(d, ["low", "tempMin", "min", "minTemp", "temperatureMin", "nightTemp"]),
        tempHigh: first(d, ["high", "tempMax", "max", "maxTemp", "temperatureMax", "dayTemp"]),
      };
    });
  }

  private async call(endpoint: string, params: Record<string, string>): Promise<unknown> {
    const resp = await fetch(this.url, {
      method: "POST",
      headers: { "X-VARIFLIGHT-KEY": this.key, "Content-Type": "application/json" },
      body: JSON.stringify({ endpoint, params }),
    });
    const text = await resp.text();
    let json: any;
    try { json = JSON.parse(text); } catch { json = undefined; }
    if (!resp.ok) {
      throw new VariFlightError(`飞常准接口错误 ${resp.status}：${(json && message(json)) || text.slice(0, 200)}`, resp.status === 403 ? 402 : 502);
    }
    if (json === undefined) throw new VariFlightError("飞常准返回的不是 JSON");
    if (json && typeof json === "object" && !Array.isArray(json)) {
      const code = json.code !== undefined ? String(json.code) : undefined;
      const hasData = json.data !== undefined && json.data !== null;
      if (code && !["0", "200", "1", "true"].includes(code) && !hasData) {
        throw new VariFlightError(`飞常准：${message(json) ?? "错误码 " + code}`);
      }
    }
    return json;
  }
}

function message(d: any): string | undefined {
  for (const k of ["message", "msg", "error", "error_msg", "errmsg"]) if (typeof d[k] === "string" && d[k]) return d[k];
}

// ───────── 解析 ─────────

export function items(json: unknown): Record<string, unknown>[] {
  if (Array.isArray(json)) return json.filter(isObj);
  if (!isObj(json)) return [];
  const data = (json as any).data;
  if (Array.isArray(data)) return data.filter(isObj);
  if (isObj(data)) {
    for (const k of ["list", "flights", "items", "result", "data"]) if (Array.isArray((data as any)[k])) return (data as any)[k].filter(isObj);
    return [data as Record<string, unknown>];
  }
  return (json as any).FlightNo !== undefined ? [json as Record<string, unknown>] : [];
}

const isObj = (x: unknown): x is Record<string, unknown> => !!x && typeof x === "object" && !Array.isArray(x);

export function flatten(d: Record<string, unknown>, prefix = ""): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(d)) {
    const key = prefix ? `${prefix}.${k}` : k;
    if (v === null || v === undefined) continue;
    if (typeof v === "string") out[key] = v;
    else if (typeof v === "number" || typeof v === "boolean") out[key] = String(v);
    else if (Array.isArray(v)) out[key] = JSON.stringify(v);
    else if (isObj(v)) for (const [kk, vv] of Object.entries(flatten(v, key))) if (!(kk in out)) out[kk] = vv;
  }
  return out;
}

export function first(d: Record<string, string>, keys: string[]): string | undefined {
  const lower: Record<string, string> = {};
  for (const [k, v] of Object.entries(d)) if (!(k.toLowerCase() in lower)) lower[k.toLowerCase()] = v;
  for (const k of keys) {
    const v = lower[k.toLowerCase()]?.trim();
    if (v && v !== "-" && v !== "--" && v.toLowerCase() !== "null") return v;
  }
}

export function parseFlight(raw: Record<string, unknown>, fallbackDate: string): Flight | undefined {
  const d = flatten(raw);
  const no = first(d, ["FlightNo", "fnum", "flight_no", "flightNumber"]);
  if (!no) return;
  const depCode = first(d, ["FlightDepcode", "DepAirportCode", "dep", "depCode"]) ?? "???";
  const arrCode = first(d, ["FlightArrcode", "ArrAirportCode", "arr", "arrCode"]) ?? "???";
  // 优先用机场表里的 IANA 时区（能处理夏令时），没有再用数据源给的偏移
  const depTZ = AIRPORTS[depCode]?.tz
    ?? tzFromOffset(first(d, ["org_timezone", "FlightDepTimezone", "depTimezone"]), first(d, ["FlightDeptimePlanDate", "DepTime", "depPlanTime"]))
    ?? "Asia/Shanghai";
  const arrTZ = AIRPORTS[arrCode]?.tz
    ?? tzFromOffset(first(d, ["dst_timezone", "FlightArrTimezone", "arrTimezone"]), first(d, ["FlightArrtimePlanDate", "ArrTime", "arrPlanTime"]))
    ?? "Asia/Shanghai";

  const departure: Times = clean({
    planned: toISO(first(d, ["FlightDeptimePlanDate", "DepTime", "depPlanTime"]), depTZ),
    estimated: toISO(first(d, ["FlightDeptimeReadyDate", "depEstimateTime", "VeryZhunReadyDeptimeDate"]), depTZ),
    actual: toISO(first(d, ["FlightDeptimeDate", "depActualTime"]), depTZ),
  });
  const arrival: Times = clean({
    planned: toISO(first(d, ["FlightArrtimePlanDate", "ArrTime", "arrPlanTime"]), arrTZ),
    estimated: toISO(first(d, ["FlightArrtimeReadyDate", "arrEstimateTime", "VeryZhunReadyArrtimeDate"]), arrTZ),
    actual: toISO(first(d, ["FlightArrtimeDate", "arrActualTime"]), arrTZ),
  });
  const stateText = first(d, ["FlightState", "state", "status"]);
  const date = departure.planned ? localDate(departure.planned, depTZ) : fallbackDate;
  const flightNo = no.toUpperCase();
  const origin: AirportRef = clean({
    code: depCode, name: first(d, ["FlightDepAirport", "DepAirportZh", "depAirportName"]) ?? AIRPORTS[depCode]?.name,
    city: first(d, ["FlightDep", "DepCityZh", "depCityName"]), terminal: first(d, ["FlightHTerminal", "DepTerminal", "depTerminal"]),
    timeZoneID: depTZ, latitude: num(first(d, ["DepAirportLat"])), longitude: num(first(d, ["DepAirportLon"])),
  });
  const destination: AirportRef = clean({
    code: arrCode, name: first(d, ["FlightArrAirport", "ArrAirportZh", "arrAirportName"]) ?? AIRPORTS[arrCode]?.name,
    city: first(d, ["FlightArr", "ArrCityZh", "arrCityName"]), terminal: first(d, ["FlightTerminal", "ArrTerminal", "arrTerminal"]),
    timeZoneID: arrTZ, latitude: num(first(d, ["ArrAirportLat"])), longitude: num(first(d, ["ArrAirportLon"])),
  });
  const shareCodes = (first(d, ["ShareFlightNo", "shareFlightNo"]) ?? "").split(/[,; /]+/).filter(s => s && s !== flightNo);
  const f: Flight = clean({
    id: "", flightNo, date,
    airline: first(d, ["FlightCompany", "airline", "AirlineName"]),
    aircraftType: first(d, ["ftype", "generic", "AircraftType", "aircraftModel", "planeType"]),
    registration: first(d, ["anum", "AircraftNumber", "aircraftNo", "PlaneNo", "RegNo", "registration", "FlightAircraftNumber"]),
    origin, destination, departure, arrival,
    phase: phase(stateText, departure, arrival), statusText: stateText,
    checkInCounters: first(d, ["CheckinTable", "checkinCounter", "CheckInTable", "checkin"]),
    boardingGate: first(d, ["BoardGate", "gate", "BoardingGate"]),
    baggageClaim: first(d, ["BaggageID", "baggage", "BaggageTurntable", "Baggage", "BaggageCarousel"]),
    onTimeRate: first(d, ["OntimeRate", "onTimeRate", "ontime"]),
    shareCodes, previous: parsePrevious(d), position: parsePosition(d),
    lastUpdated: iso(Date.now()), isDemo: false, raw: d,
    extra: parseExtra(d, depTZ, arrTZ),
  });
  f.id = flightId(f);
  return f;
}

export function parseExtra(d: Record<string, string>, depTZ: string, arrTZ: string): FlightExtra | undefined {
  const first_ = first(d, ["FirstClassCheckinTable"]);
  const biz = first(d, ["BusinessCheckinTable"]);
  const premium = first_ && biz && first_ !== biz ? `头等 ${first_} · 公务 ${biz}` : first_ ?? biz;
  const stop = first(d, ["StopFlag"]) === "1" || first(d, ["StopCity"]) ? first(d, ["StopCity", "StopAirportCode"]) : undefined;
  const e: FlightExtra = clean({
    aircraftName: first(d, ["generic"]),
    aircraftAgeYears: num(first(d, ["FlightYear"])),
    distanceKm: num(first(d, ["distance"])),
    durationMinutes: num(first(d, ["FlightDuration"])),
    checkInClose: toISO(first(d, ["LastCheckinTime"]), depTZ),
    boardingStart: toISO(first(d, ["EstimateBoardingStartTime"]), depTZ),
    boardingEnd: toISO(first(d, ["EstimateBoardingEndTime"]), depTZ),
    premiumCheckIn: premium,
    entrance: first(d, ["CheckDoor"]),
    departureStand: first(d, ["DepStandGate"]),
    arrivalStand: first(d, ["ArrStandGate"]),
    departureBridge: first(d, ["bridge"]),
    arrivalBridge: first(d, ["arr_bridge"]),
    delayReason: first(d, ["DelayReason"]),
    stopover: stop,
    departureWeather: parseWeather(first(d, ["DepWeather"])),
    arrivalWeather: parseWeather(first(d, ["ArrWeather"])),
    airlinePhone: first(d, ["airlinetel"]),
    departureAirportPhone: first(d, ["deptel"]),
    arrivalAirportPhone: first(d, ["arrtel"]),
    gateOut: toISO(first(d, ["FlightOutgateTime"]), depTZ),
    gateIn: toISO(first(d, ["FlightIngateTime"]), arrTZ),
    exitTime: toISO(first(d, ["FastestExitTime"]), arrTZ),
    cancelTime: toISO(first(d, ["FlightCancelTime"]), depTZ),
  });
  return Object.keys(e).length ? e : undefined;
}

/** "晴||||16/10" → { summary: 晴, tempHigh: 16, tempLow: 10 } */
export function parseWeather(s?: string): AirportWeather | undefined {
  if (!s) return;
  const parts = s.split("|").map(x => x.trim());
  const summary = parts.find(x => x && !/^-?\d+\/-?\d+$/.test(x));
  const temps = parts.find(x => /^-?\d+\/-?\d+$/.test(x))?.split("/");
  if (!summary && !temps) return;
  return clean({ summary: summary ?? "", tempHigh: temps?.[0], tempLow: temps?.[1] });
}

function num(s?: string): number | undefined {
  if (s === undefined) return;
  const n = Number(s);
  return Number.isFinite(n) ? n : undefined;
}

export function parsePrevious(d: Record<string, string>): PreviousFlight | undefined {
  const pre: Record<string, string> = {};
  const stripped: Record<string, string> = {};
  for (const [k, v] of Object.entries(d)) {
    const lk = k.toLowerCase();
    if (!(lk.startsWith("pre") || lk.includes(".pre"))) continue;
    pre[k] = v;
    let s = k.includes(".") ? k.slice(k.lastIndexOf(".") + 1) : k;
    for (const p of ["PreFlight", "preFlight", "Pre", "pre"]) if (s.startsWith(p)) { s = s.slice(p.length); break; }
    if (!(s in stripped)) stripped[s] = v;
  }
  if (Object.keys(pre).length === 0) return;
  const no = first(stripped, ["No", "FlightNo", "Fnum", "Number", "flight_no"]) ?? first(pre, ["preFlightNo", "PreFlightNo", "pre_flight_no"]);
  if (!no) return;
  const depCode = first(stripped, ["Depcode", "DepCode", "FlightDepcode", "Dep"]) ?? "???";
  const arrCode = first(stripped, ["Arrcode", "ArrCode", "FlightArrcode", "Arr"]) ?? "???";
  const depTZ = AIRPORTS[depCode]?.tz ?? "Asia/Shanghai";
  const arrTZ = AIRPORTS[arrCode]?.tz ?? "Asia/Shanghai";
  const departure = clean({
    planned: toISO(first(stripped, ["DeptimePlanDate", "FlightDeptimePlanDate", "DepPlanTime"]), depTZ),
    estimated: toISO(first(stripped, ["DeptimeReadyDate", "FlightDeptimeReadyDate"]), depTZ),
    actual: toISO(first(stripped, ["DeptimeDate", "FlightDeptimeDate"]), depTZ),
  });
  const arrival = clean({
    planned: toISO(first(stripped, ["ArrtimePlanDate", "FlightArrtimePlanDate", "ArrPlanTime"]), arrTZ),
    estimated: toISO(first(stripped, ["ArrtimeReadyDate", "FlightArrtimeReadyDate"]), arrTZ),
    actual: toISO(first(stripped, ["ArrtimeDate", "FlightArrtimeDate"]), arrTZ),
  });
  return {
    flightNo: no.toUpperCase(),
    origin: clean({ code: depCode, name: AIRPORTS[depCode]?.name, timeZoneID: depTZ }),
    destination: clean({ code: arrCode, name: AIRPORTS[arrCode]?.name, timeZoneID: arrTZ }),
    phase: phase(first(stripped, ["State", "FlightState", "Status"]), departure, arrival),
    departure, arrival,
  };
}

export function parsePosition(d: Record<string, string>): TrackPoint | undefined {
  const lat = Number(first(d, ["lat", "latitude", "Lat", "Latitude", "y"]));
  const lon = Number(first(d, ["lon", "lng", "longitude", "Lon", "Lng", "Longitude", "x"]));
  if (!Number.isFinite(lat) || !Number.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180 || (lat === 0 && lon === 0)) return;
  if (first(d, ["lat", "latitude", "Lat", "Latitude", "y"]) === undefined) return;
  const t = first(d, ["time", "timestamp", "updateTime", "ts"]);
  let time = iso(Date.now());
  if (t) {
    const n = Number(t);
    if (Number.isFinite(n) && n > 1e9) time = iso(n > 1e12 ? n : n * 1000);
    else time = toISO(t, "Asia/Shanghai") ?? time;
  }
  const num = (keys: string[]) => { const v = Number(first(d, keys)); return first(d, keys) !== undefined && Number.isFinite(v) ? v : undefined; };
  return clean({
    time, latitude: lat, longitude: lon,
    altitudeMeters: num(["alt", "altitude", "height", "Altitude"]),
    speedKmh: num(["speed", "spd", "groundSpeed", "Speed"]),
    heading: num(["heading", "angle", "direction", "course", "track", "Heading"]),
  });
}

export function phase(text: string | undefined, dep: Times, arr: Times): Phase {
  const t = (text ?? "").toLowerCase();
  if (t.includes("取消") || t.includes("cancel")) return "cancelled";
  if (t.includes("备降") || t.includes("divert")) return "diverted";
  if (t.includes("返航") || t.includes("return")) return "returned";
  if (t.includes("到达") || t.includes("抵达") || t.includes("arriv") || t.includes("landed")) return "arrived";
  if (t.includes("起飞") || t.includes("departed") || t.includes("airborne") || t.includes("en route")) return "departed";
  if (t.includes("登机结束") || t.includes("关舱") || t.includes("gate closed")) return "boardingClosed";
  if (t.includes("登机") || t.includes("boarding")) return "boarding";
  if (t.includes("值机") || t.includes("check")) return "checkIn";
  if (t.includes("延误") || t.includes("delay")) return "delayed";
  if (t.includes("计划") || t.includes("正常") || t.includes("schedul") || t.includes("on time")) return "scheduled";
  if (arr.actual) return "arrived";
  if (dep.actual) return "departed";
  const dm = delayMinutes(dep);
  if (dm !== undefined && dm >= 15) return "delayed";
  return text === undefined ? "scheduled" : "unknown";
}

// ───────── 时间工具 ─────────

export const iso = (ms: number) => new Date(ms).toISOString().replace(/\.\d{3}Z$/, "Z");

export function delayMinutes(t: Times): number | undefined {
  const ref = t.actual ?? t.estimated;
  if (!t.planned || !ref) return;
  return Math.round((Date.parse(ref) - Date.parse(t.planned)) / 60000);
}

export const best = (t: Times) => t.actual ?? t.estimated ?? t.planned;

/** 不是整点的时区偏移（秒）→ 可能的 IANA 时区；Etc/GMT±N 只能表示整点 */
const ODD_OFFSETS: Record<number, string[]> = {
  12600: ["Asia/Tehran"], 16200: ["Asia/Kabul"], 19800: ["Asia/Kolkata"], 20700: ["Asia/Kathmandu"],
  23400: ["Asia/Yangon"], 31500: ["Australia/Eucla"], 34200: ["Australia/Darwin"],
  37800: ["Australia/Adelaide", "Australia/Lord_Howe"], 45900: ["Pacific/Chatham"], 49500: ["Pacific/Chatham"],
  [-9000]: ["America/St_Johns"], [-12600]: ["America/St_Johns"], [-34200]: ["Pacific/Marquesas"],
};

/**
 * 数据源给的时区偏移（秒 28800 / 小时 8）→ IANA 时区名或 "Etc/GMT-8"。
 * localTime 是这一侧的当地时间，用来在有夏令时的候选里挑出那一刻偏移对得上的。
 */
export function tzFromOffset(s?: string, localTime?: string): string | undefined {
  if (!s) return;
  const n = Number(s);
  if (!Number.isFinite(n)) return;
  const sec = Math.abs(n) <= 14 ? n * 3600 : n;
  if (sec % 3600 !== 0) {
    const cands = ODD_OFFSETS[sec];
    if (!cands) return;
    const m = localTime && /^(\d{4})[-/](\d{1,2})[-/](\d{1,2})[ T](\d{1,2}):(\d{2})/.exec(localTime);
    const at = m ? Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5]) - sec * 1000 : Date.now();
    return cands.find(tz => tzOffsetMinutes(tz, at) * 60 === sec) ?? cands[0];
  }
  const h = sec / 3600;
  return h === 0 ? "UTC" : `Etc/GMT${h > 0 ? "-" : "+"}${Math.abs(h)}`;  // Etc 符号相反
}

/** 同一个当地时间，从按 from 时区理解改成按 to 时区理解 */
export function rezone(isoStr: string, from: string, to: string): string {
  const t = Date.parse(isoStr);
  if (!Number.isFinite(t)) return isoStr;
  const wall = new Date(t + tzOffsetMinutes(from, t) * 60000).toISOString().slice(0, 19).replace("T", " ");
  return toISO(wall, to) ?? isoStr;
}

/**
 * 用完整机场表（tzOf，云端 D1 里约 8000 个机场）纠正时区：
 * - 机场没时区 → 补上
 * - 解析时既不在内置表、数据源也没给偏移，只能先按北京时间算的 → 换成真实时区，并把这一侧的时间按当地时间重算
 * - 数据源偏移得到的 Etc/GMT±N → 如果那一刻偏移一致，换成正式时区名（时间不变）
 */
export function fixZones(f: Flight, tzOf: (code: string) => string | undefined): void {
  const fix = (ap: AirportRef | undefined, times: Record<string, any>[], keys: string[][]) => {
    if (!ap?.code) return;
    const real = tzOf(ap.code.toUpperCase());
    if (!real) return;
    const cur = ap.timeZoneID;
    if (!cur) { ap.timeZoneID = real; return; }
    if (cur === real) return;
    if (cur === "Asia/Shanghai") {
      times.forEach((obj, i) => { if (obj) for (const k of keys[i]) if (typeof obj[k] === "string") obj[k] = rezone(obj[k], cur, real); });
      ap.timeZoneID = real;
    } else if (/^(Etc\/|UTC$)/.test(cur)) {
      const ref = Date.parse((times[0] as any)?.planned ?? "") || Date.now();
      if (tzOffsetMinutes(cur, ref) === tzOffsetMinutes(real, ref)) ap.timeZoneID = real;
    }
  };
  const T = ["planned", "estimated", "actual"];
  fix(f.origin, [f.departure, f.extra as any], [T, ["checkInClose", "boardingStart", "boardingEnd", "gateOut", "cancelTime"]]);
  fix(f.destination, [f.arrival, f.extra as any], [T, ["gateIn", "exitTime"]]);
  if (f.previous) {
    fix(f.previous.origin, [f.previous.departure], [T]);
    fix(f.previous.destination, [f.previous.arrival], [T]);
  }
}

function tzOffsetMinutes(tz: string, at: number): number {
  const dtf = new Intl.DateTimeFormat("en-US", {
    timeZone: tz, hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit",
  });
  const p: Record<string, string> = {};
  for (const x of dtf.formatToParts(new Date(at))) p[x.type] = x.value;
  return (Date.UTC(+p.year, +p.month - 1, +p.day, +p.hour, +p.minute, +p.second) - at) / 60000;
}

/** 机场当地时间字符串 → ISO（UTC） */
export function toISO(s: string | undefined, tz: string): string | undefined {
  if (!s || s.startsWith("0000")) return;
  const n = Number(s);
  if (Number.isFinite(n) && n > 1e9) return iso(n > 1e12 ? n : n * 1000);
  if (/[zZ]$|[+-]\d{2}:?\d{2}$/.test(s) && s.includes("T")) { const t = Date.parse(s); return Number.isFinite(t) ? iso(t) : undefined; }
  const m = /^(\d{4})[-/](\d{1,2})[-/](\d{1,2})[ T](\d{1,2}):(\d{2})(?::(\d{2}))?/.exec(s);
  if (!m) return;
  const guess = Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] ?? 0));
  let utc = guess - tzOffsetMinutes(tz, guess) * 60000;
  utc = guess - tzOffsetMinutes(tz, utc) * 60000;  // 夏令时边界再校正一次
  return iso(utc);
}

/** ISO → 某时区的 yyyy-MM-dd */
export function localDate(isoStr: string, tz: string): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: tz, year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(isoStr));
}

export const hm = (isoStr: string, tz: string) =>
  new Intl.DateTimeFormat("en-GB", { timeZone: tz, hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).format(new Date(isoStr));

/** 去掉值为 undefined 的键（JSON 更干净，Swift 解码可选字段也没问题） */
function clean<T extends object>(o: T): T {
  for (const k of Object.keys(o) as (keyof T)[]) if (o[k] === undefined) delete o[k];
  return o;
}
