import { test } from "node:test";
import assert from "node:assert/strict";
import { brandIndex, brandRoute } from "../src/brands.ts";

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
  assert.equal(Object.keys(idx.airlines).length, 3);
});

test("标志路由", async () => {
  assert.equal((await brandRoute("/airline/mu.svg"))?.status, 200);
  assert.equal((await brandRoute("/airline/MU.svg"))?.headers.get("Content-Type"), "image/svg+xml");
  assert.equal((await brandRoute("/airline/FM.svg"))?.status, 404);
  assert.equal((await brandRoute("/alliance/skyteam.svg"))?.status, 200);
  assert.equal((await brandRoute("/alliance/nope.svg"))?.status, 404);
  assert.equal(await brandRoute("/api/flights"), undefined);
});
