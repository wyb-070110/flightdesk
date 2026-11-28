import { test } from "node:test";
import assert from "node:assert/strict";
import { resolvePlace } from "../src/places.ts";

test("城市名 → 查该城市所有机场", () => {
  assert.deepEqual(resolvePlace("北京"), { code: "BJS", city: true });
  assert.deepEqual(resolvePlace("上海"), { code: "SHA", city: true });
  assert.deepEqual(resolvePlace("上海市"), { code: "SHA", city: true });
  assert.deepEqual(resolvePlace("Tokyo"), { code: "TYO", city: true });
  assert.deepEqual(resolvePlace(" 伦敦 "), { code: "LON", city: true });
});

test("单机场城市名 → 机场代码", () => {
  assert.deepEqual(resolvePlace("广州"), { code: "CAN", city: false });
  assert.deepEqual(resolvePlace("西安"), { code: "XIY", city: false });
  assert.deepEqual(resolvePlace("奥克兰"), { code: "AKL", city: false });
});

test("三字码 → 只查这个机场；城市代码按城市", () => {
  assert.deepEqual(resolvePlace("sha"), { code: "SHA", city: false });   // 虹桥
  assert.deepEqual(resolvePlace("PVG"), { code: "PVG", city: false });
  assert.deepEqual(resolvePlace("pkx"), { code: "PKX", city: false });
  assert.deepEqual(resolvePlace("BJS"), { code: "BJS", city: true });
});

test("认不出的输入", () => {
  assert.equal(resolvePlace("火星"), undefined);
  assert.equal(resolvePlace("PEKING"), undefined);
  assert.equal(resolvePlace(""), undefined);
});
