# FlightDesk v2.0.0 (`anti` 分支) 完整交接文档

> **更新时间**：2026-11-29 02:25 (Asia/Shanghai)  
> **当前分支**：`anti`（基于 `main` `93a2da7` 演进，全端升级至 **v2.0.0**）  
> **工作区路径**：`/Users/york/.gemini/antigravity/worktrees/flightdesk/create_anti_branch`  
> **范围说明**：全程仅在当前 Git 仓库 `anti` 分支与已授权目标设备操作，未改动任何外部无关目录。

---

## 一、全局交付总览

本轮迭代完成了 **Cloudflare 云端 + Firebase 推送 + Android v2.0.0 + macOS v2.0.0** 四端闭环升级与真机部署：

| 端 / 模块 | 版本 / 地址 | 当前状态 | 核心交付点 |
| :--- | :--- | :---: | :--- |
| **Cloudflare Worker + D1** | `https://flightdesk.wyb070110.workers.dev` | ✅ 线上运行中 | 接入 **7,918 座全球 IATA 机场库**（D1 `airports` 表 + `/api/airports`），补齐 `isDemo: false` 兼容 Swift 解码，配齐 4 项机密（含 `FCM_SERVICE_ACCOUNT`），已导入 4 趟真实待出行航班 |
| **Firebase Hosting + FCM** | `https://flightdesk-e7c73.web.app` | ✅ 线上运行中 | 绑定项目 `flightdesk-e7c73`，注册 `app.flightdesk`，打通云端 → Google FCM → 三星手机休眠唤醒推送链路 |
| **Android 客户端** | `v2.0.0` (`versionCode = 2`) | ✅ 已装入 Z Fold 8 真机 | Android 17 Material 3 Expressive 重写、**Samsung Galaxy Z Fold 8 (`SM_F971B`) 内外屏自适应双栏**、新图标与浅/深色氛围背景、智能中转识别与粘连固定比例中转条、远期天气今日回退 |
| **macOS 客户端 + 小组件** | `v2.0.0` (`/Applications/FlightDesk.app`) | ✅ 已安装并实机验证 | macOS 27 氛围画布重设计、全局统一连续圆角 (`16pt`)、粘连固定比例中转条、远期天气回退、修复分栏背景撑高与侧栏 `52pt` 安全区点击偏移（17 项单测含像素级点击对齐验证全过） |

---

## 二、分模块架构与关键改动说明

### 1. 智能中转识别与粘连桥接条（macOS + Android 双端一致）
- **判定逻辑**：
  - Android：[TransferDetector.kt](android/app/src/main/java/app/flightdesk/data/TransferDetector.kt)
  - macOS：[TransferDetector.swift](mac/FlightDesk/Sources/FlightDesk/Core/TransferDetector.swift)
  - 规则：按起飞时间排序后，相邻两趟未取消航班若满足 **前序到达机场 == 后序出发机场**（或同城机场，如 `SHA`/`PVG`、`PEK`/`PKX`），且衔接间隔在 **`30 分钟 ~ 24 小时`** 之间，自动识别为同一中转行程（区分同机场中转与同城换乘，并按 `<90m 紧凑` / `<180m 适中` / `>=180m 充足` 着色）。否则视为两段独立行程。
- **视觉与交互结构**：
  - 同一中转行程组内 `spacing = 0`，独立中转小条（macOS `TransferBridgeStrip` / Android `TransferConnector`）上下无缝粘住两张行程卡；不同行程组之间保留常规留白（macOS `14pt` / Android `12dp`）。
  - 中转条锁定恒定长宽比 **`7.2`**（`aspectRatio(7.2)`），无论选中上方还是下方航班卡片，中转条长宽比始终恒定且不拦截点击。

### 2. 全球 7,918 座 IATA 机场库（三端同源）
- 数据源整合开源 `mwgg/Airports` 与高频中文城市/机场名覆盖，解决了 `MU6734`（大同 `DAT` → 武汉 `WUH`）等支线机场此前缺失坐标与国家码导致误判「国际」航线的问题，并增加按时区（`Asia/Shanghai` 等）兜底识别：
  - **Cloudflare D1**：表 `airports`（迁移文件 [0002_airports.sql](cloud/flightdesk-worker/migrations/0002_airports.sql)），Worker [index.ts](cloud/flightdesk-worker/src/index.ts) 新增 `enrichFlights()` 自动补全航线坐标、中文名与时区，并暴露 `GET /api/airports`。
  - **Android 离线包**：`android/app/src/main/assets/airports.json` + [Airports.kt](android/app/src/main/java/app/flightdesk/data/Airports.kt)（含无 Context 单元测试最小兜底表）。
  - **macOS 离线包**：`mac/FlightDesk/Sources/FlightDesk/Resources/airports.json` + [AirportDB.swift](mac/FlightDesk/Sources/FlightDesk/Core/AirportDB.swift)。

### 3. macOS 端 v2.0.0 重设计与关键避坑记录
- **核心文件**：
  - [FlightDeskApp.swift](mac/FlightDesk/Sources/FlightDesk/FlightDeskApp.swift)：统一无标题工具栏 `.windowToolbarStyle(.unified(showsTitle: false))`，默认窗口 `1140×780`。
  - [Components.swift](mac/FlightDesk/Sources/FlightDesk/Views/Components.swift)：定义全局统一圆角 `MacRadius.card = 16`、`MacAtmosphericBackdrop`、`TransferBridgeStrip`、`CardSurface`（纯原生 `.regularMaterial`）。
  - [ContentView.swift](mac/FlightDesk/Sources/FlightDesk/Views/ContentView.swift)：原生统一坐标系双栏分屏（支持拖拽分隔线在 `280~380pt` 调整侧栏宽度）+ `SidebarCardButtonStyle` 整卡命中。
  - [FlightDetailView.swift](mac/FlightDesk/Sources/FlightDesk/Views/FlightDetailView.swift)：当航班出行日超出 3 天天气预报范围时，自动回退显示起降地 **当地今日与明日天气**（标注 `距出行较远 · 暂显示当地今日天气`）。
- **重要避坑指南（后续维护切勿回退）**：
  1. **禁止将 `.scaledToFill()` 背景图直接作为 `ZStack` 兄弟节点放入分栏**：竖版背景图（`768×1198`）在 `820pt` 宽度下会产生约 `1285pt` 理想高度，撑破窗口导致右侧 `ScrollView` 误判内容未溢出而无法滚动。必须挂在 `.background { MacAtmosphericBackdrop() }` 上并由内部 `GeometryReader` 裁剪 + `.allowsHitTesting(false)`。
  2. **禁止在 macOS 27 侧栏中使用 `NavigationSplitView` 包裹非 `List` 的自定义 `ScrollView`**：在云端模式下顶部无横幅阻隔时，macOS 27 的 `NSGlassEffectView` + `NSScrollPocket` 会将视觉渲染层额外下推 `52pt`（工具栏高度），而鼠标命中区域仍停留在原位，造成点击位置整体向上偏移约 `52pt`。现已采用单一 `NSHostingView` 的 `HStack(spacing: 0)` 双栏布局 + 顶部 `1pt` 安全区阻隔，并通过 [UIInteractionTests.swift](mac/FlightDesk/Tests/FlightDeskTests/UIInteractionTests.swift) 截图像素比对锁死 `0px` 误差。
  3. **侧栏卡片按钮切勿使用 `.buttonStyle(.plain)`**：macOS 上 `PlainButtonStyle` 会退化为仅文字像素可点，必须使用自定义 `ButtonStyle`（`SidebarCardButtonStyle`）并在 `makeBody` 中绑定 `.contentShape(shape)`。

### 4. Android 端 v2.0.0 与 Galaxy Z Fold 8 适配
- **核心文件**：
  - [Theme.kt](android/app/src/main/java/app/flightdesk/ui/Theme.kt)：Material 3 Dynamic Color + 浅/深色双色阶 + `FlightAtmosphericBackdrop`（`bg_app_light.jpg` / `bg_app_dark.jpg`）。
  - [AdaptiveShell.kt](android/app/src/main/java/app/flightdesk/ui/AdaptiveShell.kt)：`< 600dp` 外屏单栏紧凑栈；`>= 600dp` 内屏展开态 `NavigationRail` + 首页 44%/56% List-Detail 双栏、搜索双栏、设置双栏；`AndroidManifest.xml` 已配齐折叠屏不重启 `configChanges`。
  - [HomeScreen.kt](android/app/src/main/java/app/flightdesk/ui/HomeScreen.kt) & [Components.kt](android/app/src/main/java/app/flightdesk/ui/Components.kt)：中转行程分组 + `TransferConnector` 粘连条。
  - [DetailScreen.kt](android/app/src/main/java/app/flightdesk/ui/DetailScreen.kt)：支持远期航班天气回退标注 `距出行较远 · 显示今日天气`、点击直拨机场/航司电话、轨迹大圆地图。
  - **已部署真机**：已通过 `adb` 安装至 **Samsung Galaxy Z Fold 8 (`SM_F971B`, 序列号 `RFGL71YMDHD`)**，自动注入云端配置并授予 `POST_NOTIFICATIONS` 权限。

---

## 三、本地忽略的机密与配置文件清单（绝不入库）

以下文件包含密钥或账号配置，已被 `.gitignore` 忽略，**切勿使用 `git add -f` 提交**：

1. `android/app/google-services.json`：Firebase Android 配置文件（App ID `1:511211425619:android:b4467182e600bb333fdba6`）。新环境可通过以下命令恢复：
   ```bash
   npx -y firebase-tools@latest apps:sdkconfig ANDROID 1:511211425619:android:b4467182e600bb333fdba6 --project flightdesk-e7c73 -o android/app/google-services.json
   ```
2. `cloud/flightdesk-worker/wrangler.toml`：Cloudflare Worker 本地配置（可参考同目录 `wrangler.toml.example`，线上 D1 `database_id = "1d0c24bf-80fa-4fb5-a0fc-9e9456f9ebd5"`）。线上 Worker 已配齐 4 项 Secret：`API_TOKEN`、`VARIFLIGHT_KEY`、`NTFY_TOPIC`、`FCM_SERVICE_ACCOUNT`。
3. `~/Library/Application Support/FlightDesk/cloud-token`：macOS 端本地保存的云端访问口令（权限 `0600`）。

---

## 四、常用构建、测试与发布命令速查

### 1. macOS 端测试、打包与安装
```bash
# 运行全部 17 项单元与 UI 像素对齐测试
cd mac/FlightDesk && swift test

# 编译 Release .app（含 WidgetKit 扩展与 AppIcon.icns）并覆盖安装到 /Applications
bash mac/FlightDesk/scripts/build-app.sh && \
  (killall FlightDesk 2>/dev/null || true) && \
  rm -rf /Applications/FlightDesk.app && \
  cp -R mac/FlightDesk/dist/FlightDesk.app /Applications/FlightDesk.app && \
  open /Applications/FlightDesk.app
```

### 2. Android 端单测、打包与 ADB 真机安装（需 OpenJDK 17）
```bash
export JAVA_HOME="/opt/homebrew/Cellar/openjdk@17/17.0.20.1/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="/Users/york/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

cd android && ./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 3. Cloudflare Worker 与 D1 维护
```bash
cd cloud/flightdesk-worker
npx -y wrangler deploy
npx -y wrangler secret list
npx -y wrangler d1 execute flightdesk --remote --command "SELECT COUNT(*) FROM airports;"
```

### 4. Firebase Hosting 部署
```bash
npx -y firebase-tools@latest deploy --only hosting --project flightdesk-e7c73
```

---

## 五、后续可选演进方向

1. **合并主干与打 Tag**：`anti` 分支已在 macOS `27.2` 与 Galaxy Z Fold 8 (`SM_F971B`) 双真机验证稳定，可随时合并入 `main` 并打上 `v2.0.0` 标签。
2. **双端桌面小组件细节精修**：在 Z Fold 8 内外屏桌面及 macOS 通知中心/桌面添加 FlightDesk 小组件，按实际使用习惯微调字号或增加中转提示徽章。
3. **三星系统后台保活检查**：在 Z Fold 8 真机「设置 → FlightDesk 设置页」点击「三星防休眠：加入永不休眠应用」并点击「发送测试推送」，确认锁屏待机下 FCM 秒级弹窗。
