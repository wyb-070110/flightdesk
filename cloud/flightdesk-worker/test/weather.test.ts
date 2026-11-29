// Open-Meteo 天气：解析、天气代码、URL（不联网）
import { test } from "node:test";
import assert from "node:assert/strict";
import { wmo, parseDaily, forecastUrl, airportPlace, fetchForecast } from "../src/weather.ts";

const sample = {
  daily: {
    time: ["2026-11-29", "2026-11-30", "2026-12-01"],
    weather_code: [0, 63, 95],
    temperature_2m_max: [21.4, 16.6, 18],
    temperature_2m_min: [12.2, 10.5, null],
    precipitation_probability_max: [5, 80, 30],
  },
};

test("WMO 代码转中文，和南岛旅行 app 一致", () => {
  assert.deepEqual(wmo(0), { icon: "☀️", text: "晴" });
  assert.equal(wmo(3).text, "阴");
  assert.equal(wmo(63).text, "中雨");
  assert.equal(wmo(65).text, "大雨");
  assert.equal(wmo(81).text, "阵雨");
  assert.equal(wmo(96).text, "雷雨");
  assert.equal(wmo(undefined).text, "未知");
});

test("daily 数组转 WeatherDay：日期、温度取整带 °、降水 ≥30% 才写", () => {
  const days = parseDaily(sample);
  assert.equal(days.length, 3);
  assert.deepEqual(days[0], { date: "2026-11-29", summary: "☀️ 晴", tempLow: "12°", tempHigh: "21°" });
  assert.equal(days[1].summary, "🌧 中雨 · 降水 80%");
  assert.equal(days[2].tempLow, undefined, "缺温度时不写字段");
  assert.equal(days[2].summary, "⛈ 雷雨 · 降水 30%");
  assert.throws(() => parseDaily({}), /格式不对/);
});

test("请求 URL 用机场坐标和当地时区，预报 7 天", () => {
  const p = airportPlace("akl")!;
  assert.ok(p, "AKL 应在内置机场表里");
  const u = new URL(forecastUrl(p));
  assert.equal(u.host, "api.open-meteo.com");
  assert.equal(u.searchParams.get("timezone"), "Pacific/Auckland");
  assert.equal(u.searchParams.get("forecast_days"), "7");
  assert.match(u.searchParams.get("daily")!, /weather_code/);
  assert.equal(airportPlace("ZZZ"), undefined);
});

test("接口出错时抛错，不返回假数据", async () => {
  const bad = (async () => new Response("{}", { status: 503 })) as typeof fetch;
  await assert.rejects(fetchForecast(airportPlace("PVG")!, bad), /Open-Meteo 503/);
  const ok = (async () => new Response(JSON.stringify(sample))) as typeof fetch;
  assert.equal((await fetchForecast(airportPlace("PVG")!, ok)).length, 3);
});
