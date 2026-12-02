// Firebase Cloud Messaging（HTTP v1）发送。
// 服务账号 JSON 只通过 `wrangler secret put FCM_SERVICE_ACCOUNT` 存在 Cloudflare 机密里，不进仓库。
// 流程：用服务账号私钥签一个 JWT → 换 Google access token（缓存 55 分钟）→ POST messages:send。

export interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string; // PEM, PKCS#8
  token_uri?: string;
}

export interface FcmMessage {
  title: string;
  body: string;
  /** 额外数据，全部会转成字符串放进 data 里 */
  data?: Record<string, string | number | boolean | undefined>;
}

export type SendResult = "ok" | "unregistered" | "error";

const SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";

export function parseServiceAccount(raw: string | undefined): ServiceAccount | undefined {
  if (!raw) return;
  try {
    const sa = JSON.parse(raw);
    if (sa?.project_id && sa?.client_email && sa?.private_key) return sa as ServiceAccount;
  } catch { /* 格式不对就当没配置 */ }
  return;
}

const b64url = (bytes: ArrayBuffer | Uint8Array) => {
  const u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let s = "";
  for (let i = 0; i < u8.length; i++) s += String.fromCharCode(u8[i]);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};
const b64urlJson = (o: unknown) => b64url(new TextEncoder().encode(JSON.stringify(o)));

function pemToDer(pem: string): ArrayBuffer {
  const body = pem.replace(/-----BEGIN [^-]+-----/, "").replace(/-----END [^-]+-----/, "").replace(/\s+/g, "");
  const bin = atob(body);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out.buffer;
}

/** 生成服务账号的 JWT 断言（RS256） */
export async function signJwt(sa: ServiceAccount, nowSec = Math.floor(Date.now() / 1000), scope = SCOPE): Promise<string> {
  const header = { alg: "RS256", typ: "JWT" };
  const claims = {
    iss: sa.client_email,
    scope,
    aud: sa.token_uri || DEFAULT_TOKEN_URI,
    iat: nowSec,
    exp: nowSec + 3600,
  };
  const input = `${b64urlJson(header)}.${b64urlJson(claims)}`;
  const key = await crypto.subtle.importKey(
    "pkcs8", pemToDer(sa.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"],
  );
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(input));
  return `${input}.${b64url(sig)}`;
}

/** access token 缓存接口：Worker 里用 D1 的 meta 表实现，测试里用内存 */
export interface TokenCache {
  get(): Promise<{ token: string; exp: number } | undefined>;
  set(v: { token: string; exp: number }): Promise<void>;
}

/** 换 Google access token；scope 默认 FCM，读 Drive 时传 drive.readonly（各用各的缓存） */
export async function accessToken(sa: ServiceAccount, cache: TokenCache, fetchImpl: typeof fetch = fetch, scope = SCOPE): Promise<string> {
  const now = Date.now();
  const hit = await cache.get();
  if (hit && hit.exp - now > 5 * 60_000) return hit.token;
  const assertion = await signJwt(sa, Math.floor(now / 1000), scope);
  const r = await fetchImpl(sa.token_uri || DEFAULT_TOKEN_URI, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=${encodeURIComponent("urn:ietf:params:oauth:grant-type:jwt-bearer")}&assertion=${assertion}`,
  });
  const j: any = await r.json().catch(() => ({}));
  if (!r.ok || !j.access_token) throw new Error(`Google 授权失败 ${r.status}: ${j.error_description ?? j.error ?? ""}`);
  const token = String(j.access_token);
  await cache.set({ token, exp: now + Math.min(Number(j.expires_in ?? 3600), 3600) * 1000 });
  return token;
}

/** 组装发给单个设备的 FCM v1 消息体：高优先级的纯 data 消息，由 app 自己弹通知并刷新小组件 */
export function buildMessage(token: string, msg: FcmMessage) {
  const data: Record<string, string> = { title: msg.title, body: msg.body };
  for (const [k, v] of Object.entries(msg.data ?? {})) if (v !== undefined) data[k] = String(v);
  return {
    message: {
      token,
      data,
      // 飞行中手机没网：消息在 Google 那边最多保留 24 小时，落地联网后送达；
      // 同一航班用同一个 collapse_key，离线期间积压的只留最后一条（落地摘要），不刷屏
      android: {
        priority: "HIGH",
        ttl: "86400s",
        ...(msg.data?.flightId ? { collapse_key: String(msg.data.flightId).slice(0, 60) } : {}),
      },
    },
  };
}

/** 发给一个设备。token 失效（卸载、重装）返回 "unregistered"，调用方应删掉它 */
export async function sendToDevice(
  sa: ServiceAccount, bearer: string, token: string, msg: FcmMessage, fetchImpl: typeof fetch = fetch,
): Promise<SendResult> {
  const r = await fetchImpl(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${bearer}`, "Content-Type": "application/json" },
    body: JSON.stringify(buildMessage(token, msg)),
  }).catch(() => undefined);
  if (!r) return "error";
  if (r.ok) return "ok";
  const j: any = await r.json().catch(() => ({}));
  const code = String(j?.error?.details?.find?.((d: any) => d?.errorCode)?.errorCode ?? j?.error?.status ?? "");
  if (r.status === 404 || code === "UNREGISTERED" || (r.status === 400 && code === "INVALID_ARGUMENT" && /token/i.test(j?.error?.message ?? ""))) {
    return "unregistered";
  }
  return "error";
}
