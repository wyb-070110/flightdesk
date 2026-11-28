// 用 2026-11-28 飞常准真实返回（MU5101，已去掉无关字段）测试附加信息解析
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { parseFlight, parseWeather } from "../src/variflight.ts";

const raw = JSON.parse(readFileSync(new URL("./fixture-mu5101-raw.json", import.meta.url), "utf8"));

test("真实返回：基本字段与附加信息", () => {
  const f = parseFlight(raw, "2026-11-29")!;
  assert.equal(f.flightNo, "MU5101");
  assert.equal(f.registration, "B32RF");
  assert.equal(f.boardingGate, "62");
  assert.equal(f.departure.planned, "2026-11-29T00:00:00Z");      // 08:00 北京时间
  assert.equal(f.arrival.estimated, "2026-11-29T01:59:00Z");      // 飞常准预计 09:59
  assert.equal(f.origin.latitude, 31.19779);
  const e = f.extra!;
  assert.equal(e.aircraftName, "Airbus A321-251N neo ACF");
  assert.equal(e.aircraftAgeYears, 0.5);
  assert.equal(e.distanceKm, 1178);
  assert.equal(e.durationMinutes, 119);
  assert.equal(e.checkInClose, "2026-11-28T23:30:00Z");           // 07:30 北京时间
  assert.equal(e.premiumCheckIn, "F");
  assert.equal(e.entrance, "6、7号门");
  assert.equal(e.departureStand, "262");
  assert.equal(e.arrivalStand, undefined);
  assert.equal(e.airlinePhone, "95530");
  assert.deepEqual(e.departureWeather, { summary: "晴", tempHigh: "16", tempLow: "10" });
  assert.deepEqual(e.arrivalWeather, { summary: "晴", tempHigh: "10", tempLow: "-1" });
  assert.equal(e.stopover, undefined);
  assert.equal(e.boardingStart, undefined);
});

test("天气格式", () => {
  assert.deepEqual(parseWeather("小雨||||8/3"), { summary: "小雨", tempHigh: "8", tempLow: "3" });
  assert.equal(parseWeather(""), undefined);
});
