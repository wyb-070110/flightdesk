# FlightDesk 桌面小组件视觉设计规范（macOS WidgetKit & Android Jetpack Glance 共用）

## 1. 视觉主题

> **「天际舷窗 · Atmospheric Horizon」** — 以高空舷窗与现代航空气象海报为灵感，用四档天色、平地平线与地球曲面两种地平构图、窄/宽体机剪影及语义状态徽标，让用户在不读小字的情况下，扫一眼即可分辨**航班时段、航程尺度与实时状态**。

---

## 2. 配色 Token 表

所有颜色在 SVG、SwiftUI 与 Android `colors.xml` 中保持一致。文字一律使用白色系，并通过场景图内置的顶部/底部暗角渐变（Scrim）保证 WCAG AA（≥ 4.5:1）对比度。

### 2.1 文字与表面叠加

| Token 名 | Hex | 不透明度 | 用途 |
| :--- | :--- | :--- | :--- |
| `text_primary` | `#FFFFFF` | 100% | 主三字码、主时间、航班号、关键数值 |
| `text_secondary` | `#E2E8F0` | 85% | 城市名、航站楼、登机口、副信息 |
| `text_tertiary` | `#CBD5E1` | 65% | 标签、辅助说明、历史/次要时间戳 |
| `text_strikethrough` | `#94A3B8` | 60% | 延误时的原计划时间（带删除线） |
| `text_delay_highlight` | `#FCD34D` | 100% | 延误后的新预计时间、"晚 XX 分"高亮 |
| `text_next_day` | `#FDE68A` | 95% | 跨日 `+1` 上标提示 |
| `scrim_dark` | `#060B1A` | 48%–62% | 顶部与底部文字保护渐变（内置于场景 SVG） |
| `surface_row_glass` | `#0B1224` | 46% | 大号小组件次要航班行底板 |
| `border_subtle` | `#FFFFFF` | 18% | 卡片分隔线、胶囊描边 |
| `cancelled_veil` | `#272E3B` | 72% | 取消状态降饱和灰幕叠加层 |
| `cancelled_tint` | `#64748B` | 28% | 取消状态二次去色灰雾 |

### 2.2 航班状态语义色

| Token 名 | 前景/图标 Hex | 胶囊底色 Hex | 用途 |
| :--- | :--- | :--- | :--- |
| `status_ontime` | `#E2E8F0` | `#1E293B` (78%) | 计划 / 未知（`scheduled`, `unknown`） |
| `status_boarding` | `#38BDF8` | `#0C4A6E` (85%) | 值机 / 登机 / 登机结束（`checkIn`, `boarding`, `boardingClosed`） |
| `status_airborne` | `#34D399` | `#064E3B` (85%) | 已起飞 / 飞行中（`departed`） |
| `status_landed` | `#4ADE80` | `#14532D` (85%) | 已到达（`arrived`） |
| `status_delayed` | `#FBBF24` | `#78350F` (88%) | 延误 / 备降 / 返航（`delayed`, `diverted`, `returned`） |
| `status_cancelled` | `#F87171` | `#7F1D1D` (90%) | 取消（`cancelled`） |

### 2.3 航程类型角标（SwiftUI 原生胶囊 / Android Shape Drawable）

| Token 名 | 填充 Hex | 描边 Hex | 文案 |
| :--- | :--- | :--- | :--- |
| `category_domestic` | `#38BDF8` (28%) | `#7DD3FC` (55%) | 国内 |
| `category_regional` | `#2DD4BF` (28%) | `#5EEAD4` (55%) | 地区 |
| `category_international` | `#A78BFA` (30%) | `#C4B5FD` (55%) | 国际 |
| `category_intercontinental` | `#F59E0B` (32%) | `#FCD34D` (60%) | 洲际 |

### 2.4 四档天色主色板（用于场景 SVG 与大号次要行缩略色块）

| 天色 | 顶部天顶 Hex | 中段过渡 Hex | 地平线光晕 Hex | 关键识别特征 |
| :--- | :--- | :--- | :--- | :--- |
| `dawn`（清晨） | `#28204A` | `#8A4C7C` | `#F59E6C` | 紫罗兰转暖杏橙，低位晨曦光晕 |
| `day`（白天） | `#135CA1` | `#2C8BC4` | `#8AD0EA` | 澄澈天蓝，明亮积云 / 高空卷云 |
| `dusk`（傍晚） | `#1C1236` | `#8F2D54` | `#EA6038` | 深暮紫转赤橙红，余晖剪影 |
| `night`（夜间） | `#050918` | `#0E1C40` | `#1C3464` | 深靛蓝夜空、星点与微弱大气辉光 |

---

## 3. 文字层级（macOS SwiftUI `pt` & Android `sp`）

数字一律启用等宽数字（SwiftUI `.monospacedDigit()`；Android `fontFeatureSettings = "tnum"`），防止时间跳动或倒计时抖动。

| 层级角色 | SwiftUI (pt / weight / design) | Android (sp / weight) | 行高 / 追踪 | 使用场景 |
| :--- | :--- | :--- | :--- | :--- |
| `Display IATA` | `24pt` / `.bold` / `.rounded` | `24sp` / `Bold` | tight / `+0.5` | 中号 & 大号主卡 三字码（PVG / LHR） |
| `Compact IATA` | `18pt` / `.bold` / `.rounded` | `18sp` / `Bold` | tight / `+0.3` | 小号主三字码 |
| `Hero Time` | `20pt` / `.semibold` / `.monospacedDigit` | `20sp` / `SemiBold` | `1.1` | 中号 & 大号主起降时间 |
| `Compact Time` | `15pt` / `.semibold` / `.monospacedDigit` | `15sp` / `SemiBold` | `1.1` | 小号起降时间、大号次要行时间 |
| `Flight No` | `12pt` / `.bold` / `.monospacedDigit` | `12sp` / `Bold` | `1.2` | 顶部航班号（MU5101） |
| `Status Badge` | `10.5pt` / `.semibold` | `11sp` / `SemiBold` | `1.0` | 状态胶囊、延误时长（晚 35 分） |
| `Category Tag` | `9.5pt` / `.bold` | `10sp` / `Bold` | `1.0` | 航程类型胶囊（国内 / 地区 / 国际 / 洲际） |
| `Meta / Sub` | `11pt` / `.medium` | `11sp` / `Medium` | `1.2` | 城市名、航站楼、登机口、行李转盘、时差/时长 |
| `Micro / NextDay` | `9.5pt` / `.bold` / `.monospacedDigit` | `10sp` / `Bold` | `1.0` | 跨日 `+1`、原计划删除线时间、倒计时前缀 |

---

## 4. 三种尺寸版式网格

系统已提供约 `16pt`（Android `14dp`）外围安全内边距，内容视图不再叠加额外大边距。场景 SVG 铺满整个 Widget 容器背景（`containerBackground`），主构图集中在 `viewBox="0 0 360 170"` 的中央 `170×170` 区域（`x: 95..265`），保证三种比例裁切均完整美观。

### 4.1 Small（小号：macOS 170×170 pt / Android 2×2）
重点：**扫一眼看出航班、时段、状态、起飞/倒计时**。

```
┌───────────────────────────┐
│ MU5101        [国内]      │  顶部行：航班号 + 航程类型胶囊
│ [● 登机中]                │  第二行：状态图标 + 状态文字（延误时紧跟"晚35分"）
│                           │
│ PVG  ──✈──  PEK           │  中段焦点：三字码 + 航线（飞行中按进度定位机型）
│                           │
│ 08:30  →  10:55           │  底部主时间（延误则原时间删除线+高亮新时间；跨日+1）
│ 登机口 C12 · 25分钟后      │  底部元信息：登机口/转盘 或 实时相对倒计时
└───────────────────────────┘
```

### 4.2 Medium（中号：macOS 364×170 pt / Android 4×2）
重点：**完整航线进度条 + 双端当地时间 + 延误对比 / 洲际时长与时差**。

```
┌────────────────────────────────────────────────────────┐
│ MU5101 · 东方航空  [洲际]            [● 延误 · 晚35分]  │  顶部栏：航班号+航司+航程胶囊 | 状态胶囊
│                                                        │
│ PVG               ───✈─────────                   LHR  │  中段主区：左出发三字码 | 中央航线+机型剪影 | 右到达三字码
│ 上海 T2            11h30m · -8h                 伦敦 T4 │  城市+航站楼 | 洲际时长&时差(或飞行进度%) | 城市+航站楼
│                                                        │
│ 23:45 00:20+1     登机口 E18 · 35分钟后       06:15+1  │  底部栏：出发时间(含删除线/高亮) | 中央关键动作/倒计时 | 到达时间
└────────────────────────────────────────────────────────┘
```

### 4.3 Large（大号：macOS 364×382 pt / Android 4×4）
重点：**上半主航班完整视图（约 50% 高度） + 下半最多 3 行关注航班列表（每行含独立天色缩略图、状态图标、航线与时间）**。

```
┌────────────────────────────────────────────────────────┐
│ [主航班区域 — 复用中号核心信息 + 额外值机/转盘/倒计时条]  │  高度约 175pt
│ MU5101 · 东方航空  [洲际]            [● 飞行中]         │
│ PVG  ────────✈─────  LHR                               │
│ 上海 T2   11h30m · -8h   伦敦 T4                       │
│ 23:45           剩余 4小时12分                 06:15+1  │
├────────────────────────────────────────────────────────┤  细分割线 (#FFFFFF 16%)
│ 其他关注航班 (3)                                        │  Micro 标题
│ ┌────────────────────────────────────────────────────┐ │
│ │[缩略场景] CA1501  PEK→SHA  [国内]   [●] 14:20      │ │  次要行 1（高度 ~44pt，毛玻璃暗底）
│ ├────────────────────────────────────────────────────┤ │
│ │[缩略场景] CX367   PVG→HKG  [地区]   [●] 18:10 晚20m │ │  次要行 2
│ ├────────────────────────────────────────────────────┤ │
│ │[缩略场景] NH920   PVG→NRT  [国际]   [●] 09:05      │ │  次要行 3（最多 3 行）
│ └────────────────────────────────────────────────────┘ │
└────────────────────────────────────────────────────────┘
```

---

## 5. 选图与配色规则表（macOS & Android 完全统一）

数据层通过 `flight.visual(at: now)` 输出 `category: FlightCategory` 与 `sceneTime: SceneTime`，结合 `flight.phase: FlightPhase` 决定所有视觉资源。

### 5.1 场景背景图（`scene-{time}-{haul}.jpg`，SVG 同名备用）

> **混合方案（2026-11-28 定稿）**：8 张场景背景用 Nano Banana 画的位图 `scene-*.jpg`（720×340，JPEG 质量 80，每张约 22KB，共约 180KB），两端共用同一批文件；机型剪影、状态图标继续用 SVG（线条简单、要按状态着色）。同名 `scene-*.svg` 保留为备用：加载时先找 `.jpg`，找不到再用 `.svg`。
> 位图比矢量亮，所以背景上固定叠两条暗色渐变：顶部 60pt（黑 45% → 18% → 0），底部 min(80pt, 高度 45%)（黑 0 → 22% → 50%）。安卓用同样的数值。
> 构图规则（重画位图时遵守）：上方 30%、下方 25% 不放亮色元素；画面正中水平带（航线和飞机所在处）不放月亮、太阳等亮点；最亮的天空不比 #4A90D9 更亮。原图是 16:9，按 2.12:1 从中间裁切后缩到 720×340。

- 航程分组：`domestic` / `regional` → **`short`**（平地平线 + 远山/城市轮廓 + 低空积云）；`international` / `intercontinental` → **`long`**（地球曲面大弧地平线 + 晨昏线光晕 + 高空星辰/卷云）。
- 无航班 / 空状态默认使用：`scene-night-short`。

| `sceneTime` | `domestic` / `regional` (`short`) | `international` / `intercontinental` (`long`) |
| :--- | :--- | :--- |
| `dawn`（05:00–07:59） | `scene-dawn-short` | `scene-dawn-long` |
| `day`（08:00–16:59） | `scene-day-short` | `scene-day-long` |
| `dusk`（17:00–19:59） | `scene-dusk-short` | `scene-dusk-long` |
| `night`（20:00–04:59） | `scene-night-short` | `scene-night-long` |

> **取消状态特殊处理**：当 `phase == .cancelled` 时，仍按上述规则加载场景图，但在其上方叠加灰色降饱和遮罩（`#272E3B` 72% + `#64748B` 28%，SwiftUI 同时对场景图施加 `.saturation(0.15)`），视觉上立刻呈现「航班停飞/灰暗」感。

### 5.2 机型剪影（`plane-{body}.svg`）

| `category` | 机型剪影资源名 | 视觉特征 |
| :--- | :--- | :--- |
| `domestic`, `regional` | `plane-narrow` | 单通道窄体机（A320 比例：机身修长紧凑、单排翼梢小翼） |
| `international`, `intercontinental` | `plane-wide` | 双通道宽体机（A350 比例：加长机身、高展弦比后掠翼与优雅弯刀翼梢、大型双发短舱） |

### 5.3 状态图标与语义色（`status-{icon}.svg`）

| `phase` | 状态图标资源名 | 语义色 Token | 显示文案规则 |
| :--- | :--- | :--- | :--- |
| `scheduled`, `unknown` | `status-ontime` | `status_ontime` | 计划 / 未知 |
| `checkIn`, `boarding`, `boardingClosed` | `status-boarding` | `status_boarding` | 值机中 / 登机中 / 登机结束 |
| `departed` | `status-airborne` | `status_airborne` | 飞行中（或已起飞） |
| `arrived` | `status-landed` | `status_landed` | 已到达 |
| `delayed`, `diverted`, `returned` | `status-delayed` | `status_delayed` | 延误（若 `delayMinutes > 0` 显示 `晚 XX 分`）/ 备降 / 返航 |
| `cancelled` | `status-cancelled` | `status_cancelled` | 取消 |

### 5.4 关键信息展示规则

1. **延误展示**：当 `phase == .delayed` 或 `(departureDelayMinutes ?? 0) >= 15` 且存在 `planned` 与 `estimated/actual` 时：原计划时间使用删除线（`text_strikethrough`），紧邻右侧以 `text_delay_highlight`（`#FCD34D`）高亮新的预计/实际时间，状态区或时间旁显示 `晚 XX 分`。
2. **跨日标识**：使用出发地时区日历判断出发日，使用到达地时区日历判断到达日；若目标时刻所在日期晚于出发日（`dayOffset > 0`），时间后追加 `+\(dayOffset)`（如 `+1`）。
3. **洲际专属信息**：当 `category == .intercontinental`（或跨时区长途）时，在航线下方展示计划飞行时长（如 `11h30m`）以及到达地相对出发地的时差（如 `+5h` / `-8h`，按当前参考时刻 `timeZone.secondsFromGMT(for:)` 差值计算，非整小时支持 `.5h`）。
4. **飞行中进度**：当 `phase == .departed` 时，机型剪影沿航线水平轨道按 `flight.progress(at: now)`（范围 `0.0...1.0`）定位，左侧已飞航段为高亮白线，右侧未飞航段为虚线/半透明白线。

---

## 6. Tinted / 单色模式降级规则（macOS Sonoma+ / iOS 18+）

当系统处于桌面单色/着色模式（`@Environment(\.widgetRenderingMode)` 为 `.accented` 或 `.vibrant`）时，WidgetKit 会移除或去饱和背景图，小组件必须保持清晰层次：

1. **背景层**：`SceneBackground` 在 `.accented` / `.vibrant` 模式下不渲染彩色场景图（仅保留透明或极淡系统底，避免大面积色块糊成一团）。
2. **层次区分**：所有状态胶囊与航程胶囊改用「细描边（`strokeBorder`）+ 极低透明底」表达边界，不依赖彩色填充。
3. **焦点着色（`.widgetAccentable()`）**：仅为以下高优先级视觉锚点启用 `.widgetAccentable()`：
   - 状态图标与状态文字（或延误高亮时间 / "晚 XX 分"）
   - 航线中的机型剪影与已飞进度段
   - 航程类型胶囊边框与文字
4. **取消状态**：在 tinted 模式下通过删除线航班号 + 醒目的 `status-cancelled` 图标 + "已取消" 描边胶囊传达，不依赖灰幕背景。

---

## 7. Android（Jetpack Glance）实现说明

### 7.1 SVG 导入为 VectorDrawable
1. 本规范中 `design/assets/*.svg` 严格遵循 Android VectorDrawable 支持的子集（仅含基础几何、`path`、`g`、`linearGradient`、`radialGradient` 与基础描边/填充属性，无 `filter`/`mask`/`clipPath`/`text`/CSS）。
2. 在 Android Studio 中通过 **Resource Manager → Import Drawables**（或 Gradle `svg2vector` 插件）批量导入为 `res/drawable/ic_scene_*.xml`、`ic_plane_*.xml`、`ic_status_*.xml`。
3. 所有颜色 Token 同步维护在 `design/android/colors.xml`，直接拷贝至 Android 模块 `res/values/colors.xml`。

### 7.2 Glance 图层叠加方式
Glance 的 `Box` 对应 SwiftUI 的 `ZStack`：
```kotlin
Box(modifier = GlanceModifier.fillMaxSize()) {
    // 1. 场景背景层：使用 ContentScale.Crop 对应 SwiftUI .scaledToFill()
    Image(
        provider = ImageProvider(sceneResId),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = GlanceModifier.fillMaxSize()
    )
    // 2. 取消状态灰幕（仅 phase == CANCELLED 时渲染）
    if (flight.phase == FlightPhase.CANCELLED) {
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(R.color.cancelled_veil))
        ) {}
    }
    // 3. 前景内容层（padding 14.dp）
    Column(modifier = GlanceModifier.fillMaxSize().padding(14.dp)) {
        // 顶部状态栏 / 中部航线 / 底部时间
    }
}
```
> **飞行中进度条注意**：Glance 不支持任意 `GeometryReader` 坐标偏移，可用 `Row` + `GlanceModifier.defaultWeight()` 按整数百分比（如 `weight(progressPct)` 与 `weight(100 - progressPct)`）将左实线、机型 `ImageProvider`、右虚线拼成动态进度条；或者在 `GlanceAppWidget` 更新时用 `Canvas` 离屏绘制一条轻量的航线 `Bitmap` 传给 `ImageProvider(bitmap)`。

### 7.3 `ImageProvider` 使用分工
- **场景背景（位图）**：把 `assets/scene-*.jpg` 放进 `res/drawable-nodpi/`（文件名改成 `scene_night_long.jpg` 这样的下划线写法），用 `ImageProvider(R.drawable.scene_night_long)` + `ContentScale.Crop`。资源图由桌面程序自己加载，不占 RemoteViews 的位图内存上限。上下两条暗色渐变用 `res/drawable` 里的 `<shape><gradient>` 叠在上面，数值同 5.1。
- **场景背景（矢量备用）**：如果不想带位图，`scene-*.svg` 也能导入成 VectorDrawable 使用。
- **机型剪影与状态图标**：`ImageProvider(R.drawable.ic_plane_wide)` / `ImageProvider(R.drawable.ic_status_delayed)`，配合 `ColorFilter.tint(ColorProvider(colorRes))` 实现动态语义着色（与 SwiftUI `.renderingMode(.template)` 一致）。
- **大号小组件次要行缩略图**：同样用 `ImageProvider(sceneResId)` 裁剪至 `36.dp × 36.dp` 圆角容器（`cornerRadius(8.dp)`）。

### 7.4 刷新策略（WorkManager + AlarmManager）
- **常规计划阶段（距起飞 > 3 小时）**：`WorkManager` 每 30 分钟拉取一次并调用 `FlightDeskGlanceWidget().updateAll(context)`。
- **临近登机 / 延误 / 飞行中**：切换为每 5–10 分钟刷新一次，更新 `progress` 与倒计时；Android 12+ 上倒计时可使用 `RemoteViews` `Chronometer` 或按分钟触发精确刷新。
- **跨时段天色切换**：在本地时区 05:00 / 08:00 / 17:00 / 20:00 四个边界点注册轻量定时更新，确保即使航班数据无变化，天空背景也能准时切换。
- **已到达超过 2 小时或已取消**：降低至每 60 分钟或仅在 App 前台打开时刷新，节省电量。
