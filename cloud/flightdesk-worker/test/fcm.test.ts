// 运行：node --experimental-strip-types --test test/fcm.test.ts
import { test } from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync, createVerify } from "node:crypto";
import { signJwt, buildMessage, sendToDevice, accessToken, parseServiceAccount, type ServiceAccount } from "../src/fcm.ts";

const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const sa: ServiceAccount = {
  project_id: "demo-project",
  client_email: "push@demo-project.iam.gserviceaccount.com",
  private_key: privateKey.export({ type: "pkcs8", format: "pem" }).toString(),
};
const fromB64url = (s: string) => Buffer.from(s.replace(/-/g, "+").replace(/_/g, "/"), "base64");

test("JWT 用 RS256 签名，声明正确，公钥能验证", async () => {
  const jwt = await signJwt(sa, 1_800_000_000);
  const [h, p, s] = jwt.split(".");
  assert.deepEqual(JSON.parse(fromB64url(h).toString()), { alg: "RS256", typ: "JWT" });
  const claims = JSON.parse(fromB64url(p).toString());
  assert.equal(claims.iss, sa.client_email);
  assert.equal(claims.scope, "https://www.googleapis.com/auth/firebase.messaging");
  assert.equal(claims.aud, "https://oauth2.googleapis.com/token");
  assert.equal(claims.exp - claims.iat, 3600);
  const v = createVerify("RSA-SHA256"); v.update(`${h}.${p}`);
  assert.ok(v.verify(publicKey, fromB64url(s)), "签名验证失败");
});

test("消息是高优先级纯 data 消息，值都转成字符串", () => {
  const m = buildMessage("tok", { title: "MU5101 延误", body: "晚 35 分钟", data: { type: "flight", flightId: "MU5101-2026-11-28-SHA", n: 3, skip: undefined } });
  assert.equal(m.message.android.priority, "HIGH");
  assert.equal((m.message as any).notification, undefined);
  assert.deepEqual(m.message.data, { title: "MU5101 延误", body: "晚 35 分钟", type: "flight", flightId: "MU5101-2026-11-28-SHA", n: "3" });
});

test("失效 token 识别为 unregistered，其他错误为 error", async () => {
  const mk = (status: number, body: unknown) => (async () => new Response(JSON.stringify(body), { status })) as typeof fetch;
  assert.equal(await sendToDevice(sa, "b", "t", { title: "", body: "" }, mk(200, { name: "x" })), "ok");
  assert.equal(await sendToDevice(sa, "b", "t", { title: "", body: "" }, mk(404, { error: { status: "NOT_FOUND" } })), "unregistered");
  assert.equal(await sendToDevice(sa, "b", "t", { title: "", body: "" },
    mk(400, { error: { status: "INVALID_ARGUMENT", details: [{ errorCode: "UNREGISTERED" }] } })), "unregistered");
  assert.equal(await sendToDevice(sa, "b", "t", { title: "", body: "" }, mk(500, { error: { status: "INTERNAL" } })), "error");
});

test("access token 会缓存，快过期才重新换", async () => {
  let calls = 0;
  let store: { token: string; exp: number } | undefined;
  const cache = { get: async () => store, set: async (v: any) => { store = v; } };
  const f = (async () => { calls++; return new Response(JSON.stringify({ access_token: `at-${calls}`, expires_in: 3599 })); }) as typeof fetch;
  assert.equal(await accessToken(sa, cache, f), "at-1");
  assert.equal(await accessToken(sa, cache, f), "at-1");
  assert.equal(calls, 1);
  store = { token: "old", exp: Date.now() + 60_000 }; // 1 分钟后过期 → 重新换
  assert.equal(await accessToken(sa, cache, f), "at-2");
});

test("服务账号解析：缺字段或不是 JSON 都当没配置", () => {
  assert.equal(parseServiceAccount(undefined), undefined);
  assert.equal(parseServiceAccount("not json"), undefined);
  assert.equal(parseServiceAccount(JSON.stringify({ project_id: "p" })), undefined);
  assert.equal(parseServiceAccount(JSON.stringify(sa))?.project_id, "demo-project");
});
