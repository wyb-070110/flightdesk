import { test } from "node:test";
import assert from "node:assert/strict";
import { brandIndex, brandRoute, FALLBACK_AIRLINES, wrapPng } from "../src/brands.ts";

// 用假的 fetch 模拟 jsDelivr，测试索引整理逻辑（不联网）
const airlines = [
  { name: "China Eastern Airlines", slug: "china-eastern-airlines", iata: "MU", alliance: "SkyTeam", branding: { primary_color: "#1a4fa3" } },
  { name: "China Southern Airlines", slug: "china-southern-airlines", iata: "CZ", alliance: null },
  { name: "Qatar Airways", slug: "qatar-airways", iata: "QR", alliance: "oneworld" },
  { name: "Qatar Airways Cargo", slug: "qatar-airways-cargo", iata: "QR" },
  { name: "No Code Air", slug: "no-code" },
];
const alliances = [
  { name: "SkyTeam", slug: "skyteam" }, { name: "oneworld", slug: "oneworld" }, { name: "Star Alliance", slug: "star-alliance" },
];
globalThis.fetch = (async (url: string) => {
  if (url.endsWith("/airlines.json")) return new Response(JSON.stringify(airlines));
  if (url.endsWith("/alliances.json")) return new Response(JSON.stringify(alliances));
  if (url.endsWith(".svg")) return new Response("<svg/>");
  if (url.endsWith("/AQ.png")) return new Response(new Uint8Array([0x89, 0x50, 0x4e, 0x47]), { headers: { "Content-Type": "image/png" } });
  return new Response("", { status: 404 });
}) as typeof fetch;

test("二字码索引：联盟、颜色、客运优先", async () => {
  const idx = await brandIndex();
  assert.equal(idx.airlines.MU.alliance, "skyteam");
  assert.equal(idx.airlines.MU.color, "#1a4fa3");
  assert.equal(idx.airlines.CZ.alliance, undefined);
  assert.equal(idx.airlines.QR.slug, "qatar-airways");
  assert.equal(idx.alliances.skyteam.zh, "天合联盟");
  assert.equal(idx.alliances["star-alliance"].zh, "星空联盟");
  // soaring-symbols 里的 3 家 + 补充名单（和这 3 家不重叠）
  assert.equal(Object.keys(idx.airlines).length, 3 + Object.keys(FALLBACK_AIRLINES).length);
  assert.equal(idx.airlines.AQ.slug, "kiwi-AQ");
});

test("标志路由", async () => {
  assert.equal((await brandRoute("/airline/mu.svg"))?.status, 200);
  assert.equal((await brandRoute("/airline/MU.svg"))?.headers.get("Content-Type"), "image/svg+xml");
  assert.equal((await brandRoute("/airline/XX.svg"))?.status, 404);
  // 补充航司：取 Kiwi 的 PNG 包成 SVG；取不到就 404
  const aq = await brandRoute("/airline/AQ.svg");
  assert.equal(aq?.status, 200);
  assert.ok((await aq!.text()).includes("data:image/png;base64,"));
  assert.equal((await brandRoute("/airline/FM.svg"))?.status, 404);
  assert.equal((await brandRoute("/alliance/skyteam.svg"))?.status, 200);
  assert.equal((await brandRoute("/alliance/nope.svg"))?.status, 404);
  assert.equal(await brandRoute("/api/flights"), undefined);
});

test("补充名单收录九元，不收 Kiwi 上是别家标志或占位图的代码", () => {
  assert.equal(FALLBACK_AIRLINES.AQ, "9 Air");
  assert.equal(FALLBACK_AIRLINES.GY, undefined);
  assert.equal(FALLBACK_AIRLINES.MI, undefined);
  assert.equal(FALLBACK_AIRLINES.YI, undefined);
});

test("PNG 包成带 data: 图片的 SVG", () => {
  const png = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 1, 2, 3]);
  const svg = wrapPng(png);
  assert.ok(svg.startsWith("<svg "));
  assert.ok(svg.includes(`href="data:image/png;base64,${btoa(String.fromCharCode(...png))}"`));
});
