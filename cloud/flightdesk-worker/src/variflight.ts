// 飞常准数据源 + 解析。逻辑移植自 Mac 版 VariFlightProvider.swift，输出 JSON 与 Swift 的 Flight Codable 一致
// （日期一律 ISO8601、不带毫秒，Mac 端用 .iso8601 解码）。
import { AIRPORTS } from "./airports";

export type Phase = "scheduled" | "checkIn" | "boarding" | "boardingClosed" | "departed" | "arrived"
  | "delayed" | "cancelled" | "diverted" | "returned" | "unknown";

export interface Times { planned?: string; estimated?: string; actual?: string }
export interface AirportRef { code: string; name?: string; city?: string; terminal?: string; timeZoneID?: string }
export interface TrackPoint { time: string; latitude: number; longitude: number; altitudeMeters?: number; speedKmh?: number; heading?: number }
export interface PreviousFlight { flightNo: string; origin: AirportRef; destination: AirportRef; phase: Phase; departure: Times; arrival: Times }
export interface Flight {
  id: string;
  flightNo: string; date: string; airline?: string; aircraftType?: string; registration?: string;
  origin: AirportRef; destination: AirportRef; departure: Times; arrival: Times;
  phase: Phase; statusText?: string; checkInCounters?: string; boardingGate?: string; baggageClaim?: string;
  onTimeRate?: string; shareCodes: string[]; previous?: PreviousFlight; position?: TrackPoint;
  lastUpdated: string; isDemo: boolean; raw: Record<string, string>;
}
export interface WeatherDay { date: string; summary: string; tempLow?: string; tempHigh?: string }

export const flightId = (f: { flightNo: string; date: string; origin: { code: string } }) =>
  `${f.flightNo}-${f.date}-${f.origin.code}`;

export class VariFlightError extends Error {
  constructor(message: string, readonly status = 502) { super(message); }
}

// ───────── 请求 ─────────

export class VariFlight {
  constructor(private key: string, private url: string) {}

  async flightsByNumber(fnum: string, date: string): Promise<Flight[]> {
    const json = await this.call("flight", { fnum, date });
    return items(json).map(d => parseFlight(d, date)).filter((f): f is Flight => !!f);
  }

  async flightsByRoute(from: string, to: string, date: string): Promise<Flight[]> {
    let list = items(await this.call("flights", { dep: from, arr: to, date })).map(d => parseFlight(d, date)).filter(Boolean) as Flight[];
    if (list.length === 0) {
      list = items(await this.call("flights", { depcity: from, arrcity: to, date })).map(d => parseFlight(d, date)).filter(Boolean) as Flight[];
    }
    return list;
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
  const depTZ = AIRPORTS[depCode]?.tz ?? tzFromOffset(first(d, ["org_timezone", "FlightDepTimezone", "depTimezone"])) ?? "Asia/Shanghai";
  const arrTZ = AIRPORTS[arrCode]?.tz ?? tzFromOffset(first(d, ["dst_timezone", "FlightArrTimezone", "arrTimezone"])) ?? "Asia/Shanghai";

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
    timeZoneID: depTZ,
  });
  const destination: AirportRef = clean({
    code: arrCode, name: first(d, ["FlightArrAirport", "ArrAirportZh", "arrAirportName"]) ?? AIRPORTS[arrCode]?.name,
    city: first(d, ["FlightArr", "ArrCityZh", "arrCityName"]), terminal: first(d, ["FlightTerminal", "ArrTerminal", "arrTerminal"]),
    timeZoneID: arrTZ,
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
  });
  f.id = flightId(f);
  return f;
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

/** "+08:00" 形式的偏移，或 IANA 时区；返回 IANA 或 "Etc/GMT-8" */
function tzFromOffset(s?: string): string | undefined {
  if (!s) return;
  const n = Number(s);
  if (!Number.isFinite(n)) return;
  const sec = Math.abs(n) <= 14 ? n * 3600 : n;
  if (sec % 3600 !== 0) return;
  const h = sec / 3600;
  return h === 0 ? "UTC" : `Etc/GMT${h > 0 ? "-" : "+"}${Math.abs(h)}`;  // Etc 符号相反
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
