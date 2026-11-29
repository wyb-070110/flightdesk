// 跨时区：内置机场表以外的机场、半小时时区、前序航班
import { test } from "node:test";
import assert from "node:assert/strict";
import { parseFlight, tzFromOffset, rezone, fixZones, hm } from "../src/variflight.ts";

const raw = (arr: string, off: string, arrTime = "2027-02-27 12:00:00") => ({
  FlightNo: "XX1", FlightDepcode: "PEK", FlightArrcode: arr,
  FlightDeptimePlanDate: "2027-02-27 02:30:00", FlightArrtimePlanDate: arrTime,
  org_timezone: "28800", dst_timezone: off,
});

test("半小时时区：数据源给的偏移不再退回北京时间", () => {
  assert.equal(tzFromOffset("19800"), "Asia/Kolkata");
  assert.equal(tzFromOffset("20700"), "Asia/Kathmandu");
  assert.equal(tzFromOffset("37800", "2027-01-10 10:00:00"), "Australia/Adelaide");   // 南半球夏天
  assert.equal(tzFromOffset("37800", "2027-07-10 10:00:00"), "Australia/Lord_Howe");  // 冬天只有豪勋爵岛是 +10:30
  assert.equal(tzFromOffset("46800"), "Etc/GMT-13");
  assert.equal(tzFromOffset("8"), "Etc/GMT-8");
  const f = parseFlight(raw("QQD", "19800"), "2027-02-27")!;     // 不在内置表的机场
  assert.equal(f.destination.timeZoneID, "Asia/Kolkata");
  assert.equal(f.arrival.planned, "2027-02-27T06:30:00Z");       // 当地 12:00 = UTC 06:30
});

test("rezone：同一个当地时间换时区理解", () => {
  assert.equal(rezone("2027-02-27T04:00:00Z", "Asia/Shanghai", "Asia/Kolkata"), "2027-02-27T06:30:00Z");
  assert.equal(rezone("2027-07-01T04:00:00Z", "Asia/Shanghai", "Europe/London"), "2027-07-01T11:00:00Z"); // 夏令时 +1
});

test("fixZones：没有偏移、只能按北京时间算的机场，用完整机场表纠正并重算时间", () => {
  const f = parseFlight({ ...raw("QQX", ""), LastCheckinTime: "2027-02-27 01:45:00" }, "2027-02-27")!;
  assert.equal(f.destination.timeZoneID, "Asia/Shanghai");       // 解析时只能先当北京时间
  f.previous = {
    flightNo: "XX0", phase: "scheduled",
    origin: { code: "QQY", timeZoneID: "Asia/Shanghai" }, destination: { code: "PEK", timeZoneID: "Asia/Shanghai" },
    departure: { planned: "2027-02-26T14:00:00Z" }, arrival: { planned: "2027-02-26T22:00:00Z" },  // 前序从伦敦 22:00 起飞（按北京时间存成了 14:00Z）
  };
  const table: Record<string, string> = { QQX: "Europe/Paris", QQY: "Europe/London", PEK: "Asia/Shanghai" };
  fixZones(f, c => table[c]);
  assert.equal(f.destination.timeZoneID, "Europe/Paris");
  assert.equal(f.arrival.planned, "2027-02-27T11:00:00Z");       // 巴黎冬令时 12:00 = UTC 11:00
  assert.equal(hm(f.arrival.planned!, "Europe/Paris"), "12:00");
  assert.equal(f.departure.planned, "2027-02-26T18:30:00Z");     // 北京那一侧不动
  assert.equal(f.extra?.checkInClose, "2027-02-26T17:45:00Z");
  assert.equal(f.previous.origin.timeZoneID, "Europe/London");
  assert.equal(f.previous.departure.planned, "2027-02-26T22:00:00Z");
  assert.equal(f.date, "2027-02-27");
});

test("fixZones：数据源偏移正确时不改时间，只换正式时区名", () => {
  const f = parseFlight(raw("QQZ", "46800", "2027-02-27 18:40:00"), "2027-02-27")!;
  const before = f.arrival.planned;
  fixZones(f, c => (c === "QQZ" ? "Pacific/Auckland" : undefined));
  assert.equal(f.destination.timeZoneID, "Pacific/Auckland");
  assert.equal(f.arrival.planned, before);
  fixZones(f, c => (c === "QQZ" ? "Asia/Tokyo" : undefined));       // 表和数据源对不上：信数据源
  assert.equal(f.destination.timeZoneID, "Pacific/Auckland");
});
