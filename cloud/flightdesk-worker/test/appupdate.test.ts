import { test } from "node:test";
import assert from "node:assert/strict";
import { parseApkName, pickLatest } from "../src/appupdate.ts";

test("从文件名读版本号", () => {
  assert.deepEqual(parseApkName("FlightDesk-v11-2.3.4.apk"), { versionCode: 11, versionName: "2.3.4" });
  assert.equal(parseApkName("FlightDesk-v11-2.3.4 (1).apk"), undefined);   // Drive 重名副本不算
  assert.equal(parseApkName("notes.txt"), undefined);
});

test("挑版本号最大的（不是最新上传的）", () => {
  const r = pickLatest([
    { id: "a", name: "FlightDesk-v9-2.3.2.apk", size: "6223262" },
    { id: "b", name: "FlightDesk-v11-2.3.4.apk", size: "6223263", sha256Checksum: "abc" },
    { id: "c", name: "FlightDesk-v10-2.3.3.apk" },
    { id: "d", name: "readme.txt" },
  ]);
  assert.equal(r?.id, "b");
  assert.equal(r?.versionCode, 11);
  assert.equal(r?.size, 6223263);
  assert.equal(r?.sha256, "abc");
  assert.equal(pickLatest([]), undefined);
});
