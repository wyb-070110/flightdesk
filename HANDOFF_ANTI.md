# FlightDesk `anti` 分支工作交接文档

> 更新时间：2026-11-29 00:44 (Asia/Shanghai)  
> 工作分支：`anti`（基于 `main` commit `93a2da7` 创建）  
> 约束遵守：全程仅在当前仓库 `anti` 分支操作，**未对 `~/.junshi/work` 目录做任何改动**。

---

## 一、本分支完成了什么

### 1. Android 17 (Material 3 Expressive) 全套 UI 重写
- **移除硬编码深蓝主题**：[Theme.kt](android/app/src/main/java/app/flightdesk/ui/Theme.kt) 接入系统 **Dynamic Color (Material You)** 动态取色，提供完整的浅色/深色双色阶 (`FlightTheme.pageBackground` / `cardContainer` / `innerContainer`) 与自适应高对比度语义色对 (`FlightTheme.semantic`)，自动同步系统状态栏与导航栏图标明暗。
- **消除冷启动闪烁**：拆分 [themes.xml](android/app/src/main/res/values/themes.xml) 与 [values-night/themes.xml](android/app/src/main/res/values-night/themes.xml)，匹配系统浅色/深色启动画布。
- **Material 3 Expressive 视觉语言**：全量重写 [Components.kt](android/app/src/main/java/app/flightdesk/ui/Components.kt)、[HomeScreen.kt](android/app/src/main/java/app/flightdesk/ui/HomeScreen.kt)、[SearchScreen.kt](android/app/src/main/java/app/flightdesk/ui/SearchScreen.kt)、[DetailScreen.kt](android/app/src/main/java/app/flightdesk/ui/DetailScreen.kt)、[SettingsScreen.kt](android/app/src/main/java/app/flightdesk/ui/SettingsScreen.kt)，采用无边框 `24dp`/`28dp` 色阶容器、`LargeTopAppBar` 折叠大标题、胶囊按钮与 Rounded 图标，并修复了 `Icons.AutoMirrored.Rounded.Login` 弃用警告（编译 0 警告）。

### 2. Samsung Galaxy Z Fold 8 主副屏自适应布局
- **折叠连续性**：[AndroidManifest.xml](android/app/src/main/AndroidManifest.xml) 配置 `resizeableActivity="true"` 与 `configChanges="screenSize|smallestScreenSize|screenLayout|orientation"`，折叠/展开切换主副屏时不重启 Activity。
- **自适应外壳**：新增 [AdaptiveShell.kt](android/app/src/main/java/app/flightdesk/ui/AdaptiveShell.kt) 并接入 [MainActivity.kt](android/app/src/main/java/app/flightdesk/MainActivity.kt)，以 `600dp` 为断点无缝切换：
  - **副屏折叠态 (`< 600dp`)**：单栏紧凑导航栈，保留右上角设置按钮与右下角胶囊「查航班」FAB。
  - **主屏展开态 (`>= 600dp`)**：左侧 `NavigationRail`（快捷查询 FAB + 航班/查航班/设置三项直达）：
    - **航班页**：44% / 56% **List-Detail 双栏**，左侧列表卡片带选中高亮态，右侧独立 `28dp` 圆角面板实时呈现选中航班详情（避开状态栏与手势条）。
    - **查航班页**：左查询表单 + 右结果列表双栏工作台。
    - **设置页**：左云端连接与推送 + 右云端状态双栏面板。

### 3. 全新应用图标与浅色/深色双氛围背景
- **Android Adaptive Icon**：
  - 导入 `ic_launcher_art.jpg` 至 `res/drawable-nodpi/`，配合 [colors.xml](android/app/src/main/res/values/colors.xml) (`#0C1829`) 与 [ic_launcher_foreground.xml](android/app/src/main/res/drawable/ic_launcher_foreground.xml)（`15%` 安全区内缩），生成 [mipmap-anydpi-v26/ic_launcher.xml](android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml) 与 `ic_launcher_round.xml`，确保地球与机头在任意桌面图标形状下均不裁切。
- **动态氛围背景**：
  - 新增 `FlightAtmosphericBackdrop`（位于 [Theme.kt](android/app/src/main/java/app/flightdesk/ui/Theme.kt)），浅色模式渲染晴空云海 (`bg_app_light.jpg`，已裁切消除原图顶部 13% 接缝线)，深色模式渲染深夜大圆航图 (`bg_app_dark.jpg`)，底部平滑融入页面色阶，顶栏与侧栏透明承托。

### 4. Firebase Hosting + Google FCM 推送 + Cloudflare Worker 闭环
- **Firebase 项目**：已关联现有项目 `flightdesk-e7c73`（[.firebaserc](.firebaserc)）。
- **Firebase Hosting**：配置 [firebase.json](firebase.json) 与 [public/index.html](public/index.html)，已部署上线：
  - 线上地址：https://flightdesk-e7c73.web.app
- **Android 应用注册与 FCM 启用**：
  - 已在 `flightdesk-e7c73` 注册 Android 应用 `FlightDesk`（包名 `app.flightdesk`，App ID：`1:511211425619:android:b4467182e600bb333fdba6`）。
  - 已拉取 `android/app/google-services.json`（已被 `android/.gitignore` 忽略，**不进 git 仓库**）。
  - [SettingsScreen.kt](android/app/src/main/java/app/flightdesk/ui/SettingsScreen.kt) 推送区升级为展示 **谷歌推送 (FCM) 状态**、提供「刷新并注册 FCM 推送令牌」按钮，并在三星设备上自动展示「三星防休眠：加入永不休眠应用」快捷按钮。
- **Cloudflare Worker 云端配置**：
  - 已向线上 Worker `flightdesk` 写入机密 `FCM_SERVICE_ACCOUNT`（与既有 `API_TOKEN`、`NTFY_TOPIC`、`VARIFLIGHT_KEY` 组成完整 4 项机密，`wrangler.toml` 已被 `.gitignore` 忽略）。

---

## 二、已完成的实机验证（`emulator-5554`）

- ✅ Gradle 构建：`./gradlew assembleDebug` 0 错误 0 警告，触发 `:app:processDebugGoogleServices` 成功打包 FCM。
- ✅ 折叠屏硬件状态实测：通过 `cmd device_state state 0`（副屏）与 `OPENED`（主屏）验证双模式无缝切换。
- ✅ 浅色 / 深色模式实测：云海浅色背景与大圆航图深色背景对比度、卡片层次与文字可读性正常。
- ✅ Firebase 与推送实测：
  - `logcat` 确认：`I FirebaseInitProvider: FirebaseApp initialization successful`。
  - 设置页实测「刷新并注册 FCM 推送令牌」与「发送测试推送」，返回 `测试推送已发送`。

---

## 三、接手者常用命令

### 1. 构建并安装 Android APK（需 OpenJDK 17）
```bash
export JAVA_HOME=/opt/homebrew/Cellar/openjdk@17/17.0.20.1/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=/Users/york/Library/Android/sdk
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
> 若在新机器上首次构建缺少 `android/app/google-services.json`（因 `.gitignore` 忽略），运行以下命令即可重新拉取：
> ```bash
> npx -y firebase-tools@latest apps:sdkconfig ANDROID 1:511211425619:android:b4467182e600bb333fdba6 --project flightdesk-e7c73 -o android/app/google-services.json
> ```

### 2. 部署 Firebase Hosting
```bash
npx -y firebase-tools@latest deploy --only hosting --project flightdesk-e7c73
```

### 3. 检查 Cloudflare Worker 机密
```bash
cd cloud/flightdesk-worker
npx -y wrangler secret list
```

---

## 四、后续建议待办

1. **Z Fold 8 真机验收**：安装最新 `app-debug.apk` 到真机后，进入 **设置** 点击「刷新并注册 FCM 推送令牌」并开启三星「永不休眠应用」，锁屏实测真机 FCM 弹窗。
2. **Glance 桌面小组件调优**：在 Z Fold 8 主副屏桌面添加 FlightDesk 小组件，检查 2×2 / 4×2 在不同网格密度下的文字与背景适配。
3. **合并发布**：确认真机体验满意后，可将 `anti` 分支合并回 `main` 并按需推送至远端。
