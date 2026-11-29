// 机场天气：Open-Meteo（免费、不需要 key，数据来自各国气象机构的预报模型），
// 和南岛旅行 app 用的是同一个源。不再调用飞常准的天气接口（每次 ¥0.1）。
// 文档：https://open-meteo.com/en/docs ；非商业使用免费。

import { AIRPORTS } from "./airports.ts";
import type { WeatherDay } from "./variflight";

/** WMO 天气代码 → 图标 + 中文（与南岛旅行 app 的 wx.js 一致） */
export function wmo(code: number | null | undefined): { icon: string; text: string } {
  const c = Number(code);
  if (c === 0) return { icon: "☀️", text: "晴" };
  if (c === 1) return { icon: "🌤", text: "大致晴" };
  if (c === 2) return { icon: "⛅", text: "多云" };
  if (c === 3) return { icon: "☁️", text: "阴" };
  if (c === 45 || c === 48) return { icon: "🌫", text: "雾" };
  if (c >= 51 && c <= 57) return { icon: "🌦", text: "毛毛雨" };
  if (c >= 61 && c <= 65) return { icon: "🌧", text: c === 65 ? "大雨" : c === 63 ? "中雨" : "小雨" };
  if (c === 66 || c === 67) return { icon: "🌧", text: "冻雨" };
  if (c >= 71 && c <= 77) return { icon: "🌨", text: "雪" };
  if (c >= 80 && c <= 82) return { icon: "🌦", text: "阵雨" };
  if (c === 85 || c === 86) return { icon: "🌨", text: "阵雪" };
  if (c >= 95) return { icon: "⛈", text: "雷雨" };
  return { icon: "🌡", text: "未知" };
}

export interface Place { lat: number; lon: number; tz: string }

/** 三字码 → 坐标和时区；不在内置机场表里返回 undefined */
export function airportPlace(code: string): Place | undefined {
  const a = AIRPORTS[code.toUpperCase()];
  return a ? { lat: a.lat, lon: a.lon, tz: a.tz } : undefined;
}

export function forecastUrl(p: Place, days = 7): string {
  const q = new URLSearchParams({
    latitude: p.lat.toFixed(3),
    longitude: p.lon.toFixed(3),
    daily: "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max",
    timezone: p.tz,
    forecast_days: String(days),
  });
  return `https://api.open-meteo.com/v1/forecast?${q}`;
}

/** 把 Open-Meteo 的 daily 数组转成 FlightDesk 的 WeatherDay（日期是机场当地日期 yyyy-MM-dd） */
export function parseDaily(json: any): WeatherDay[] {
  const d = json?.daily;
  if (!d || !Array.isArray(d.time)) throw new Error("Open-Meteo 返回格式不对");
  return d.time.map((date: string, i: number) => {
    const w = wmo(d.weather_code?.[i]);
    const rain = d.precipitation_probability_max?.[i];
    const t = (v: unknown) => (typeof v === "number" && Number.isFinite(v) ? `${Math.round(v)}°` : undefined);
    const day: WeatherDay = {
      date,
      summary: `${w.icon} ${w.text}${typeof rain === "number" && rain >= 30 ? ` · 降水 ${Math.round(rain)}%` : ""}`,
    };
    const lo = t(d.temperature_2m_min?.[i]), hi = t(d.temperature_2m_max?.[i]);
    if (lo) day.tempLow = lo;
    if (hi) day.tempHigh = hi;
    return day;
  });
}

export async function fetchForecast(p: Place, fetchImpl: typeof fetch = fetch, days = 7): Promise<WeatherDay[]> {
  const r = await fetchImpl(forecastUrl(p, days), { headers: { "User-Agent": "FlightDesk (personal flight tracker)" } });
  if (!r.ok) throw new Error(`Open-Meteo ${r.status}`);
  return parseDaily(await r.json());
}
