// 刷新节奏和落地摘要（纯函数，单独放一个文件方便测试）
import type { Flight, Times } from "./variflight";

const best = (t: Times) => t.actual ?? t.estimated ?? t.planned;
const hm = (isoStr: string, tz: string) =>
  new Intl.DateTimeFormat("en-GB", { timeZone: tz, hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).format(new Date(isoStr));

/** 自适应刷新间隔（秒）：>7 天 3 天一次；1–7 天 12 小时；3–24h 6 小时；最后 3 小时按 POLL_MINUTES（30 分钟）；飞行中不查、预计落地时再查；落地后等行李转盘 */
export function pollInterval(f: Flight, minutes: number, now: number): number | undefined {
  // 每次查询 ¥0.5，只在信息真正会变的时候查（一班国内航班约 12 次 ≈ ¥6）
  if (f.phase === "cancelled") return;
  // 兜底：计划到达已过 6 小时（没有到达时间就按起飞后 12 小时），不管状态显示什么都停查。
  // 飞常准偶尔状态卡在"已起飞"或"计划"，不加这条会每 10–30 分钟查一次，直到 7 天后被清理。
  // 大面积延误时预计时间比计划晚：取两者中较晚的，别把还在飞的航班停掉
  const latest = (t: Times) => Math.max(-Infinity, ...[t.planned, t.estimated].filter(Boolean).map(s => Date.parse(s!)));
  const arrT = latest(f.arrival), depT = latest(f.departure);
  const over = Number.isFinite(arrT) ? arrT + 6 * 3600_000 : Number.isFinite(depT) ? depT + 12 * 3600_000 : undefined;
  if (over !== undefined && now > over) return;
  if (f.phase === "arrived") {
    if (f.baggageClaim) return;                       // 行李转盘已经知道了，不用再查
    const arr = best(f.arrival);
    return arr && now - Date.parse(arr) < 3600_000 ? 20 * 60 : undefined;   // 落地后 1 小时内每 20 分钟等转盘（最多 3 次）
  }
  if (f.phase === "departed") {
    // 飞行中状态不会变、手机也没网：不查，到预计落地时间再查（之后每 20 分钟，直到确认落地）
    const arr = Date.parse(best(f.arrival) ?? "");
    if (!Number.isFinite(arr)) return 60 * 60;
    return now < arr ? undefined : 20 * 60;
  }
  const dep = best(f.departure);
  if (!dep) return 3 * 3600;
  const hours = (Date.parse(dep) - now) / 3600_000;
  if (hours > 7 * 24) return 72 * 3600;               // 一周以上：三天一次（航司改期也会发邮件）
  if (hours > 24) return 12 * 3600;                   // 1–7 天：半天一次
  if (hours > 3) return 6 * 3600;                     // 3–24 小时：6 小时一次（登机口一般起飞前 1–2 小时才公布）
  return minutes * 60;                                // 最后 3 小时：POLL_MINUTES（默认 30 分钟）
}

/** 落地时只推一条：实际到达时间、行李转盘、下一班（转机）。飞行中手机没网，落地后看这一条就够了 */
export function landingSummary(f: Flight, next?: Flight): { title: string; body: string } {
  const tz = f.destination.timeZoneID ?? "Asia/Shanghai";
  const arr = best(f.arrival);
  const lines = [
    `到达 ${f.destination.city ?? f.destination.name ?? f.destination.code}${f.destination.terminal ? " " + f.destination.terminal : ""}`,
    f.baggageClaim ? `行李转盘 ${f.baggageClaim}` : "行李转盘待公布，公布后再提醒你",
  ];
  if (next) {
    const ntz = next.origin.timeZoneID ?? tz;
    const dep = best(next.departure);
    const gap = dep && arr ? Math.round((Date.parse(dep) - Date.parse(arr)) / 60000) : undefined;
    lines.push(`下一班 ${next.flightNo}${dep ? " " + hm(dep, ntz) + " 起飞" : ""}` +
      (next.boardingGate ? ` · 登机口 ${next.boardingGate}` : "") +
      (gap !== undefined && gap > 0 ? `（还有 ${Math.floor(gap / 60) ? Math.floor(gap / 60) + " 小时 " : ""}${gap % 60} 分钟）` : ""));
  }
  return { title: `${f.flightNo} 已落地${arr ? " " + hm(arr, tz) : ""}`, body: lines.join("\n") };
}

/** 起飞前 2 小时到起飞后 1 小时（延误还没飞）之间、还没起飞的航班：手机该显示常驻通知了 */
export function shouldPin(f: Flight, now: number): boolean {
  if (f.phase === "departed" || f.phase === "arrived" || f.phase === "cancelled") return false;
  const dep = Date.parse(best(f.departure) ?? "");
  if (!Number.isFinite(dep)) return false;
  return dep - now <= 2 * 3600_000 && now - dep < 3600_000;
}

/**
 * 配了 FlightAware 之后，什么时候才值得花 ¥0.5 调飞常准拿细节（登机口 / 值机柜台 / 行李转盘 / 前序航班）：
 * - 起飞前 3 小时到起飞（含地面延误）：每小时一次，拿值机柜台、登机口和变更
 * - 落地后转盘还没出来：每 25 分钟一次，转盘出来就停
 * 其余时间（远期、飞行中、到达后已知转盘）都只用 FlightAware。一班国内航班大约 4–6 次（约 ¥2–3）
 */
export function needVariflight(f: Flight, lastVf: number, now: number): boolean {
  if (f.phase === "cancelled" || f.phase === "departed") return false;
  if (f.phase === "arrived") return !f.baggageClaim && now - lastVf >= 25 * 60_000;
  const dep = Date.parse(best(f.departure) ?? "");
  if (!Number.isFinite(dep)) return false;
  const hours = (dep - now) / 3600_000;
  return hours <= 3 && hours > -2 && now - lastVf >= 55 * 60_000;
}
