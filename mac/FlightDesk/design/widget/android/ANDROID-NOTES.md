# 安卓小组件实现笔记（2026-11-28 读官方文档整理）

来源：developer.android.com（Glance、App widgets、Android 16/17 行为变更）和 developer.samsung.com（Flex Window、应用休眠）。
没查到的内容在最后一节单列，不要凭印象补。

## 1. 技术栈
- **Jetpack Glance 1.2.0**（当前稳定版）。依赖 `androidx.glance:glance-appwidget:1.2.0`，可选 `glance-material3:1.2.0`；需要开启 Compose 插件（`kotlin("plugin.compose")`），`buildFeatures { compose = true }`。
- minSdk 默认 23 起；1.3.0-alpha 要求 compileSdk 37 + AGP 9.2，**先用 1.2.0 稳定版**，compileSdk 36（本机已装 android-35 / 36）。
- Glance 有自己的一套组件，不能混用普通 Compose UI；不支持自定义字体，阴影和形状要用 drawable XML。

## 2. 最小结构
- `class FlightWidget : GlanceAppWidget()`，在 `provideGlance` 里做 I/O（运行在主线程，用 `withContext(Dispatchers.IO)`），然后 `provideContent { ... }`。
- `class FlightWidgetReceiver : GlanceAppWidgetReceiver()`，manifest 里注册 `APPWIDGET_UPDATE`，加 `android.appwidget.provider` meta-data。
- provider XML 的 `initialLayout` 必须是 `@layout/glance_default_loading_layout`。
- receiver 有 10 秒限制，联网等耗时工作放进 WorkManager 的 `CoroutineWorker`，最后调 `FlightWidget().updateAll(context)`。

## 3. 尺寸（文档的典型 5×4 网格，三星实际格子会不同）
| 规格 | targetCell | minWidth × minHeight | 对应 macOS |
|---|---|---|---|
| 2×2 | 2/2 | 130dp × 117dp | 小号 |
| 4×2 | 4/2 | 276dp × 117dp | 中号 |
| 4×4 | 4/4 | 276dp × 249dp | 大号 |
- 用 `SizeMode.Responsive(setOf(DpSize(130.dp,117.dp), DpSize(276.dp,117.dp), DpSize(276.dp,249.dp)))`，在组合里读 `LocalSize.current` 选小 / 中 / 大版式。折叠屏内外屏格子不同，Responsive 会自动挑最合适的一档。
- 圆角：`GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)`（系统值，最大 28dp，Android 12+）。
- 最外层加 `appWidgetBackground()`，Android 12+ 打开 app 时有平滑过渡。

## 4. 图片
- 场景位图：`assets/scene-*.jpg` 放 `res/drawable-nodpi/scene_*.jpg`，用 `GlanceModifier.background(ImageProvider(R.drawable.scene_night_long), contentScale = ContentScale.Crop)` 或 `Image(...)`。
- 机型剪影、状态图标：SVG 导入成 VectorDrawable，用 `ColorFilter.tint(...)` 按状态着色。
- **Android 17 新限制**：RemoteViews 里位图内存超过 `6 × 宽 × 高` 字节，targetSdk 37 的 app 会直接抛 `IllegalArgumentException`。资源图（resId）由桌面程序自己加载，不算在内，所以背景一律用资源图，不要在代码里解码成 Bitmap 传进去。
- 上下两条暗色渐变用 `res/drawable/scrim_top.xml`、`scrim_bottom.xml`（`<shape><gradient>`），数值见 DESIGN-widget.md 5.1。

## 5. 刷新
- `updatePeriodMillis` 最小 30 分钟，官方建议尽量少（不超过每小时一次）。**设为 0**，自己用 WorkManager 控制节奏（周期任务最短 15 分钟）。
- 状态变化最可靠的触发方式是云端推送，Mac 端已经用 ntfy 推了；安卓 app 收到推送或用户打开 app 时立刻 `updateAll`。
- 倒计时：Glance 没有 `Text(style: .relative)`，可以用 Android 的 `Chronometer`（通过 `AndroidRemoteViews` 嵌入），或只显示"14:20 起飞"这类绝对时间 + 刷新时更新"还有 X 小时"。
- 天色切换：在 05/08/17/20 点各排一个 WorkManager 一次性任务刷新。

## 6. 三星特有
- **应用休眠**：约 3 天没用的 app 进入"休眠应用"，Job / Alarm 被限制；约 16 天进入"深度休眠"，完全不更新。只能引导用户在 设置 → 电池 → 后台使用限制 → **永不休眠的应用** 里加入（可用 intent `com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY` 打开这个页面，包名 `com.samsung.android.lool`，`activity_type=2`）。
- **外屏（Flex Window）小组件**：receiver 再加一条 meta-data `com.samsung.android.appwidget.provider` 指向 `<samsung-appwidget-provider display="sub_screen" />`；provider XML 需要 `widgetCategory="keyguard"`、`resizeMode="horizontal|vertical"`，示例尺寸 352dp × 339dp。文档只写了 Z Flip5，新机型和 Android 17 上能否生效**未核实**，需要真机测试。
- 三星官方**没有**公开的 One UI 小组件设计规范（圆角、边距、透明度），按 Android 系统值走。

## 7. 未查到 / 待真机验证
- 三星实际的格子 dp 尺寸、外屏小组件尺寸
- 外屏小组件在本机（SM-F971B，Android 17）上是否支持
- `GlanceStateDefinition` 的完整用法、`ContentScale` 枚举值（Image 参考页 404）
- 生成式预览 API 的确切方法名（文档写 `setWidgetPreviews`，发布说明写 `setWidgetPreview`）
