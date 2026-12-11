import { test } from "node:test";
import assert from "node:assert/strict";
import { pollInterval, landingSummary } from "../src/schedule.ts";
import { buildMessage } from "../src/fcm.ts";

const now = Date.parse("2026-11-29T00:00:00Z");
const at = (h: number) => new Date(now + h * 3600_000).toISOString();
const base = (over: any = {}) => ({
  id: "MU5104-2026-11-29-PEK", flightNo: "MU5104", date: "2026-11-29",
  origin: { code: "PEK", city: "北京", terminal: "T2", timeZoneID: "Asia/Shanghai" },
  destination: { code: "SHA", city: "上海", terminal: "T2", timeZoneID: "Asia/Shanghai" },
  departure: { planned: at(30) }, arrival: { planned: at(32) }, phase: "scheduled",
  shareCodes: [], raw: {}, lastUpdated: at(0), isDemo: false, ...over,
}) as any;

test("省钱刷新节奏", () => {
  assert.equal(pollInterval(base(), 15, now), 12 * 3600);                                   // 1–7 天
  assert.equal(pollInterval(base({ departure: { planned: at(7 * 24 + 1) }, arrival: { planned: at(7 * 24 + 3) } }), 15, now), 72 * 3600); // 一周以上：三天一次
  assert.equal(pollInterval(base({ departure: { planned: at(7 * 24 - 1) }, arrival: { planned: at(7 * 24 + 1) } }), 15, now), 12 * 3600); // 刚进一周
  assert.equal(pollInterval(base({ departure: { planned: at(10) } }), 15, now), 6 * 3600);  // 3–24 小时
  assert.equal(pollInterval(base({ departure: { planned: at(2) } }), 15, now), 15 * 60);    // 最后 3 小时
  // 飞行中不查，到预计落地时间才查（之后每 20 分钟直到确认落地）
  const inAir = { departure: { planned: at(-1) }, arrival: { planned: at(1) }, phase: "departed" };
  assert.equal(pollInterval(base(inAir), 15, now), undefined);
  assert.equal(pollInterval(base({ ...inAir, arrival: { planned: at(1), estimated: at(-0.1) } }), 15, now), 20 * 60);
  assert.equal(pollInterval(base({ ...inAir, arrival: {} }), 15, now), 60 * 60);          // 不知道落地时间：一小时一次
  assert.equal(pollInterval(base({ phase: "arrived", arrival: { actual: at(-0.5) } }), 15, now), 20 * 60); // 等转盘
  assert.equal(pollInterval(base({ phase: "arrived", arrival: { actual: at(-0.5) }, baggageClaim: "28" }), 15, now), undefined);
  assert.equal(pollInterval(base({ phase: "arrived", arrival: { actual: at(-2) } }), 15, now), undefined);
  assert.equal(pollInterval(base({ phase: "cancelled" }), 15, now), undefined);
});

test("状态卡住也会停查：计划到达过去 6 小时后不再查", () => {
  const past = { departure: { planned: at(-10) }, arrival: { planned: at(-7) } };
  assert.equal(pollInterval(base({ ...past, phase: "departed" }), 15, now), undefined);   // 卡在"已起飞"
  assert.equal(pollInterval(base({ ...past, phase: "scheduled" }), 15, now), undefined);  // 卡在"计划"
  // 计划到达才过 5 小时，还在正常延误范围内：照常查
  assert.equal(pollInterval(base({ departure: { planned: at(-8) }, arrival: { planned: at(-5) }, phase: "departed" }), 15, now), 20 * 60);
  // 延误 8 小时：预计到达还没过，不停查（飞行中等到预计落地再查）
  assert.equal(pollInterval(base({ ...past, arrival: { planned: at(-7), estimated: at(1) }, phase: "scheduled" }), 15, now), 15 * 60);
  assert.equal(pollInterval(base({ ...past, arrival: { planned: at(-7), estimated: at(-0.2) }, phase: "departed" }), 15, now), 20 * 60);
  // 没有到达时间：起飞后 12 小时停
  assert.equal(pollInterval(base({ departure: { planned: at(-13) }, arrival: {}, phase: "departed" }), 15, now), undefined);
});

test("落地摘要：到达时间、转盘、下一班", () => {
  const f = base({ phase: "arrived", arrival: { planned: at(2), actual: "2026-11-29T02:38:00Z" }, baggageClaim: "28" });
  const next = base({ id: "MU6734-x", flightNo: "MU6734", origin: { code: "SHA", timeZoneID: "Asia/Shanghai" },
    departure: { planned: "2026-11-29T04:45:00Z" }, boardingGate: "C12" });
  const s = landingSummary(f, next);
  assert.equal(s.title, "MU5104 已落地 10:38");
  assert.equal(s.body, "到达 上海 T2\n行李转盘 28\n下一班 MU6734 12:45 起飞 · 登机口 C12（还有 2 小时 7 分钟）");
  assert.equal(landingSummary({ ...f, baggageClaim: undefined }).body, "到达 上海 T2\n行李转盘待公布，公布后再提醒你");
});

test("FCM 消息保留 24 小时，同航班只留最新", () => {
  const m: any = buildMessage("tok", { title: "t", body: "b", data: { flightId: "MU5104-2026-11-29-PEK" } });
  assert.equal(m.message.android.ttl, "86400s");
  assert.equal(m.message.android.collapse_key, "MU5104-2026-11-29-PEK");
  assert.equal((buildMessage("tok", { title: "t", body: "b" }) as any).message.android.collapse_key, undefined);
});

import { shouldPin } from "../src/schedule.ts";
test("起飞前 2 小时开始常驻，起飞后收起", () => {
  assert.equal(shouldPin(base({ departure: { planned: at(3) } }), now), false);
  assert.equal(shouldPin(base({ departure: { planned: at(1.9) } }), now), true);
  assert.equal(shouldPin(base({ departure: { planned: at(-0.5) }, phase: "delayed" }), now), true);   // 延误还没飞
  assert.equal(shouldPin(base({ departure: { planned: at(1) }, phase: "departed" }), now), false);
  assert.equal(shouldPin(base({ departure: { planned: at(-2) } }), now), false);
});
