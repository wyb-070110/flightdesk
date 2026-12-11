import { test } from "node:test";
import assert from "node:assert/strict";
import {
  mergeAero, pickFlight, flightsWindow, scheduleUnchanged, splitFlightNo, aeroPosition, type AeroFlight,
} from "../src/aeroapi.ts";
import { needVariflight } from "../src/schedule.ts";

const now = Date.parse("2026-12-11T00:00:00Z");
const at = (h: number) => new Date(now + h * 3600_000).toISOString().replace(/\.\d{3}Z$/, "Z");
const vfFlight = (over: any = {}) => ({
  id: "MU5104-2026-12-11-PEK", flightNo: "MU5104", date: "2026-12-11",
  origin: { code: "PEK", terminal: "T2", timeZoneID: "Asia/Shanghai" },
  destination: { code: "SHA", terminal: "T2", timeZoneID: "Asia/Shanghai" },
  departure: { planned: at(2) }, arrival: { planned: at(4) }, phase: "scheduled",
  checkInCounters: "F01-F10", shareCodes: [], raw: { FlightNo: "MU5104" }, lastUpdated: at(-1), isDemo: false, ...over,
}) as any;
const aero = (over: Partial<AeroFlight> = {}): AeroFlight => ({
  fa_flight_id: "CES5104-1", origin: { code_iata: "PEK" }, destination: { code_iata: "SHA" },
  scheduled_out: at(2), scheduled_in: at(4), departure_delay: 0, ...over,
});

test("splitFlightNo 拆航司和航班号", () => {
  assert.deepEqual(splitFlightNo("MU5104"), ["MU", "5104"]);
  assert.deepEqual(splitFlightNo("9C8888"), ["9C", "8888"]);
  assert.deepEqual(splitFlightNo("CA0981"), ["CA", "981"]);
  assert.equal(splitFlightNo("hello"), undefined);
});

test("flightsWindow：40 小时内查航班状态，更远只能查时刻表", () => {
  const w = flightsWindow(at(10), now)!;
  assert.equal(w.start, at(-2));
  assert.equal(w.end, at(22));
  assert.equal(flightsWindow(at(39), now)!.end, at(47));      // 不能超过 2 天后
  assert.equal(flightsWindow(at(41), now), undefined);
  assert.equal(flightsWindow(undefined, now), undefined);
});

test("pickFlight 按出发机场和最接近的计划时间挑", () => {
  const list = [
    aero({ fa_flight_id: "yesterday", scheduled_out: at(-22) }),
    aero({ fa_flight_id: "other-leg", origin: { code_iata: "SHA" } }),
    aero({ fa_flight_id: "today", scheduled_out: at(2.1) }),
  ];
  assert.equal(pickFlight(list, "PEK", at(2))?.fa_flight_id, "today");
  assert.equal(pickFlight([aero({ scheduled_out: at(20) })], "PEK", at(2)), undefined);   // 差 18 小时不是这一班
});

test("scheduleUnchanged：时刻表里还有、时间差不到 5 分钟才算没变", () => {
  const s = [{ origin_iata: "PEK", scheduled_out: at(500) }];
  assert.equal(scheduleUnchanged(s, "PEK", at(500)), true);
  assert.equal(scheduleUnchanged(s, "PEK", at(500.5)), false);   // 改了 30 分钟
  assert.equal(scheduleUnchanged([], "PEK", at(500)), false);
});

test("mergeAero 保留飞常准的细节，只更新状态和时间", () => {
  const old = vfFlight({ boardingGate: "C12", extra: { delayReason: "流控" } });
  const { flight, state } = mergeAero(old, aero({ estimated_out: at(2.5), departure_delay: 1800, gate_origin: "C12" }), {}, now);
  assert.equal(flight.checkInCounters, "F01-F10");
  assert.equal(flight.extra?.delayReason, "流控");
  assert.equal(flight.boardingGate, "C12");
  assert.equal(flight.departure.estimated, at(2.5));
  assert.equal(flight.phase, "delayed");
  assert.equal(flight.statusText, "延误");
  assert.equal(state.faId, "CES5104-1");
  assert.equal(state.delayed, true);
  assert.equal(old.phase, "scheduled");   // 不改原对象
});

test("mergeAero 只在 FlightAware 自己的读数变了时才覆盖（不和飞常准来回跳）", () => {
  // 飞常准说登机口 C15、预计 10:40；FlightAware 一直说 C12、10:30 → 保留飞常准的
  const old = vfFlight({ boardingGate: "C15", departure: { planned: at(2), estimated: at(2.66) } });
  const st = { gate: "C12", estOut: at(2.5) };
  const r1 = mergeAero(old, aero({ gate_origin: "C12", estimated_out: at(2.5) }), st, now);
  assert.equal(r1.flight.boardingGate, "C15");
  assert.equal(r1.flight.departure.estimated, at(2.66));
  // FlightAware 的读数变了（登机口改 D3、预计再晚 1 小时）→ 采用
  const r2 = mergeAero(old, aero({ gate_origin: "D3", estimated_out: at(3.5) }), st, now);
  assert.equal(r2.flight.boardingGate, "D3");
  assert.equal(r2.flight.departure.estimated, at(3.5));
});

test("mergeAero 状态：起飞、落地、取消；延误只在自己说过时撤销", () => {
  assert.equal(mergeAero(vfFlight(), aero({ actual_off: at(-0.2) }), {}, now).flight.phase, "departed");
  const landed = mergeAero(vfFlight({ phase: "departed" }), aero({ actual_off: at(-2), actual_on: at(-0.1) }), {}, now).flight;
  assert.equal(landed.phase, "arrived");
  assert.equal(landed.arrival.actual, at(-0.1));
  assert.equal(mergeAero(vfFlight(), aero({ cancelled: true }), {}, now).flight.phase, "cancelled");
  // 飞常准说延误，FlightAware 没说过延误 → 不撤销
  assert.equal(mergeAero(vfFlight({ phase: "delayed" }), aero({ departure_delay: 0 }), {}, now).flight.phase, "delayed");
  // FlightAware 之前说延误、现在恢复 → 撤销
  assert.equal(mergeAero(vfFlight({ phase: "delayed" }), aero({ departure_delay: 0 }), { delayed: true }, now).flight.phase, "scheduled");
  // 登机中这种飞常准才有的状态不会被 FlightAware 改回"计划"
  assert.equal(mergeAero(vfFlight({ phase: "boarding" }), aero(), {}, now).flight.phase, "boarding");
});

test("mergeAero：航司改了时刻（差 5 分钟以上）才改计划时间", () => {
  assert.equal(mergeAero(vfFlight(), aero({ scheduled_out: at(2.05) }), {}, now).flight.departure.planned, at(2));
  assert.equal(mergeAero(vfFlight(), aero({ scheduled_out: at(3) }), {}, now).flight.departure.planned, at(3));
});

test("aeroPosition 换算单位", () => {
  const p = aeroPosition({ latitude: 31.2, longitude: 121.3, altitude: 350, groundspeed: 450, heading: 180, timestamp: at(0) })!;
  assert.equal(p.altitudeMeters, 10668);
  assert.equal(p.speedKmh, 833);
  assert.equal(p.time, at(0));
  assert.equal(aeroPosition(undefined), undefined);
});

test("needVariflight：只在起飞前 3 小时和等行李转盘时调飞常准", () => {
  const f = (h: number, over: any = {}) => vfFlight({ departure: { planned: at(h) }, ...over });
  assert.equal(needVariflight(f(30), 0, now), false);                           // 远期
  assert.equal(needVariflight(f(10), 0, now), false);                           // 起飞前 10 小时
  assert.equal(needVariflight(f(2.5), 0, now), true);                           // 起飞前 3 小时内
  assert.equal(needVariflight(f(2.5), now - 30 * 60_000, now), false);          // 半小时前刚查过
  assert.equal(needVariflight(f(2.5), now - 60 * 60_000, now), true);           // 一小时一次
  assert.equal(needVariflight(f(-1, { phase: "departed" }), 0, now), false);    // 飞行中
  assert.equal(needVariflight(f(-3, { phase: "arrived" }), 0, now), true);      // 等转盘
  assert.equal(needVariflight(f(-3, { phase: "arrived", baggageClaim: "28" }), 0, now), false);
  assert.equal(needVariflight(f(-3, { phase: "arrived" }), now - 10 * 60_000, now), false);
  assert.equal(needVariflight(f(1, { phase: "cancelled" }), 0, now), false);
});
