# FlightDesk 项目进展与安卓接力报告

> 更新时间：2026-11-28 22:59 (Asia/Shanghai)  
> 源码目录：`~/.junshi/work/flight-app` / `~/Documents/GitHub/flightdesk`

---

## 一、项目干了什么（背景与全貌）

**项目名称**：FlightDesk ✈️  
**项目目标**：轻量级自用航班出行助手（跨 macOS / Android / Cloudflare 云端）。数据接入飞常准官方开放平台，重点解决国内及非国行安卓手机（如三星）在应用休眠后无法及时接收航班动态、起降延误推送的问题。

### 核心功能与架构链路
1. **Cloudflare Worker 云端服务** (`cloud/flightdesk-worker/`)：
   - 托管关注列表，后台按距起飞时间自适应轮询飞常准 API。
   - 状态发生变动时，通过 **ntfy** (FCM 通道) 推送至手机端，即使客户端关闭或休眠也能准时弹窗。
2. **macOS 原生客户端** (`mac/FlightDesk/`)：
   - 原生 SwiftUI 界面（支持菜单栏常驻与主窗口查看）。
   - 展示大圆航线地图轨迹、登机口、值机柜台、行李转盘、前序航班等关键信息。
   - 配套 Gmail 出票邮件自动导入脚本（Apps Script）。
3. **桌面小组件重构与 AI 场景生图** (`flight-widget-design` & `flight-widget-nanobanana`)：
   - 规划了“4 档天色（清晨/白天/黄昏/夜间）× 2 种航程（短途城市天际线 / 洲际地球弧线）”共 8 组背景规范。
   - 使用 Nano Banana 生成全套高质感插画背景位图，并在文字上下留出半透明暗带，保证白色文字清晰可读。
4. **Android 客户端开发** (`android/`)：
   - 原生 Jetpack Compose (Material3) 界面全套移植。
   - Jetpack Glance 桌面小组件开发与背景适配。
   - 集成 FCM 消息监听器 (`FlightMessagingService`)。

---

## 二、当前干到哪了（现状盘点）

目前代码仓库状态为干净的最新版（Commit `93a2da7`），安卓端已具备端到端闭环的基石：

| 模块 | 当前状态 | 详细说明 |
| :--- | :---: | :--- |
| **Compose 前端界面** | ✅ **已就绪** | `HomeScreen`, `SearchScreen`, `DetailScreen`, `SettingsScreen`, `FlightMap` 均已完成。 |
| **小组件资产** | ✅ **已导入** | 8 组场景图放入 `res/drawable-nodpi/scene_*`，并配置顶部/底部渐变暗带。 |
| **桌面微件 (Glance)** | ✅ **已实现** | `FlightWidget.kt` 与 WorkManager 后台刷新 `WidgetRefreshWorker.kt` 已接入。 |
| **网络与数据层** | ✅ **已连通** | `FlightRepo`、`CloudApi`、FCM 推送与设备注册模块完整。 |
| **Gradle 构建与打包** | ✅ **编译成功** | 基于 OpenJDK 17 构建成功，产出 `app-debug.apk`（约 64MB）。 |
| **本地运行环境** | ✅ **设备在线** | 本地 `adb` 检测到正在运行的 Android 模拟器 `emulator-5554`。 |

---

## 三、需要继续干什么（接力路线）

后续安卓 APK 开发与落地的关键动作：

### 1. 模拟器部署与功能验证（首要任务）
- 执行 `adb install -r app/build/outputs/apk/debug/app-debug.apk` 将包推送到 `emulator-5554`。
- 启动验证应用在空状态、演示数据（Demo Mode）下的页面流畅度，重点检查 Navigation 路由和地图渲染。

### 2. Glance 桌面小组件效果调优
- 在模拟器桌面添加 FlightDesk 桌面小组件。
- 验证不同尺寸卡片（2×2 正方形、4×2 中卡片）的排版与文字阴影，确保 Nano Banana 背景与航班数据不发生裁切冲突。

### 3. 云端连接与真机推送联调
- 配置 Cloudflare Worker 地址，测试向服务端注册 FCM Token 并验证推送端到端是否闭环。
