# FlightDesk 项目状态总览 (v2.0.0)

> **更新时间**：2026-11-29 02:25 (Asia/Shanghai)  
> **当前活跃分支**：`anti`（详细技术交接与避坑指南见 [HANDOFF_ANTI.md](HANDOFF_ANTI.md)）

---

## 一、项目定位

**FlightDesk** 是一套跨 **macOS + Android（含折叠屏）+ Cloudflare Worker/D1 + Firebase FCM** 的自用航班动态追踪系统。通过云端定时轮询飞常准数据并经由 FCM / ntfy 主动推送，解决移动端后台休眠漏收登机口、延误变动通知的痛点，同时在桌面与手机提供统一视觉语言的行程卡片、中转衔接计算、大圆航线图与起降地天气。

---

## 二、v2.0.0 各模块完成度盘点

| 模块 | 状态 | 版本 / 说明 |
| :--- | :---: | :--- |
| **Cloudflare Worker & D1** | ✅ 已上线 | `https://flightdesk.wyb070110.workers.dev`，内置 7,918 座全球 IATA 机场库，配齐飞常准与 FCM 服务账号密钥，已托管 4 趟待出行航班（`MU6734`、`MU2593`、`HU7715`、`HU7931`）。 |
| **Firebase Hosting & FCM** | ✅ 已上线 | 项目 `flightdesk-e7c73`，Hosting 地址 `https://flightdesk-e7c73.web.app`，Android FCM 通道已打通。 |
| **macOS 客户端 + Widget** | ✅ 已装机 (`v2.0.0`) | 安装于 `/Applications/FlightDesk.app`；完成 macOS 27 氛围背景重设计、全局 `16pt` 统一圆角、固定长宽比粘连中转条、远期天气今日回退及像素级点击热区/滚动回归验证（17/17 测试通过）。 |
| **Android 客户端 + Glance** | ✅ 已装机 (`v2.0.0`) | 已通过 `adb` 部署至真机 **Galaxy Z Fold 8 (`SM_F971B`)** 及折叠模拟器；完成 Android 17 M3 Expressive 重写、内外屏 `600dp` 自适应双栏、新图标与双背景、粘连中转条及远期天气回退（4/4 单测通过）。 |

---

## 三、下一步建议

- 阅读 [HANDOFF_ANTI.md](HANDOFF_ANTI.md) 获取完整架构说明、关键避坑记录、机密恢复方法及四端常用命令。
- 验收无误后可将 `anti` 分支通过 Pull Request 或本地 `git merge anti` 合并回 `main`，并创建 `v2.0.0` Release 标签。
