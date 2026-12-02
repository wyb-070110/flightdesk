// 安卓 app 自动更新：从 Google Drive「FlightDesk 安装包」文件夹找最新版 APK，转发给手机。
// - 用 FCM 同一个服务账号读 Drive（drive.readonly）；文件夹只需共享给服务账号，不用公开
// - 版本号从文件名读：FlightDesk-v<versionCode>-<versionName>.apk
// - 手机用原来的云端口令访问 /api/app/*

export const DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.readonly";

export interface ApkRelease {
  id: string;           // Drive 文件 id
  name: string;
  versionCode: number;
  versionName: string;
  size?: number;
  sha256?: string;
  modifiedTime?: string;
}

const NAME = /^FlightDesk-v(\d+)-(\d+(?:\.\d+)*)\.apk$/;

export function parseApkName(name: string): { versionCode: number; versionName: string } | undefined {
  const m = NAME.exec(name.trim());
  return m ? { versionCode: Number(m[1]), versionName: m[2] } : undefined;
}

/** 从 Drive 文件列表里挑版本号最大的 APK */
export function pickLatest(files: { id: string; name: string; size?: string | number; sha256Checksum?: string; modifiedTime?: string }[]): ApkRelease | undefined {
  let best: ApkRelease | undefined;
  for (const f of files) {
    const v = parseApkName(f.name);
    if (!v) continue;
    if (!best || v.versionCode > best.versionCode) {
      best = { id: f.id, name: f.name, ...v, size: f.size != null ? Number(f.size) : undefined, sha256: f.sha256Checksum, modifiedTime: f.modifiedTime };
    }
  }
  return best;
}

export async function listFolder(token: string, folderId: string, fetchImpl: typeof fetch = fetch) {
  const q = `'${folderId.replace(/'/g, "")}' in parents and trashed = false`;
  const url = "https://www.googleapis.com/drive/v3/files?pageSize=200&orderBy=modifiedTime desc"
    + "&fields=" + encodeURIComponent("files(id,name,size,sha256Checksum,modifiedTime)")
    + "&q=" + encodeURIComponent(q);
  const r = await fetchImpl(url, { headers: { Authorization: `Bearer ${token}` } });
  const j: any = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(`读取 Google Drive 失败 ${r.status}: ${j?.error?.message ?? ""}`);
  return (j.files ?? []) as { id: string; name: string; size?: string; sha256Checksum?: string; modifiedTime?: string }[];
}

/** 下载某个 Drive 文件（流式转发给手机） */
export function downloadFile(token: string, fileId: string, fetchImpl: typeof fetch = fetch): Promise<Response> {
  return fetchImpl(`https://www.googleapis.com/drive/v3/files/${encodeURIComponent(fileId)}?alt=media`, {
    headers: { Authorization: `Bearer ${token}` },
  });
}
