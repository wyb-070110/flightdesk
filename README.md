# FlightDesk ✈️

一个自用的轻量航班助手：Mac 菜单栏 app + Cloudflare 云端，数据来自飞常准官方接口。
做它是因为飞常准、航旅纵横在没有国内推送通道的安卓手机（比如三星）上，app 休眠后就收不到航班变化通知。

## 功能
- **查航班**：按航班号或航线、按出发地当地日期查询
- **航班详情**：计划 / 预计 / 实际时间、延误、值机柜台、登机口、行李转盘、航站楼、机型机号、准点率、共享航班、前序航班、起降机场天气
- **地图**：大圆航线、实时位置、飞过的轨迹
- **起飞前常驻通知**（安卓）：起飞前 2 小时起，锁屏和通知栏常驻值机柜台、建议入口、登机口和起飞倒计时，起飞后自动消失；安卓 16+ 请求显示为实时更新（三星 Now Bar）
- **云端盯航班**：Cloudflare Worker 每 5 分钟检查，状态有变化就通过 [ntfy](https://ntfy.sh) 推到手机（走 FCM，休眠也能收到）；Mac 关机也不影响
- **Gmail 自动导入**：Google Apps Script 每 10 分钟扫描出票邮件，找到的航班云端直接关注（不用 AI，邮件正文不离开 Google）
- **短信导入**（安卓）：收到航司 / 订票平台的出票短信时识别航班号、日期、起降城市，云端直接关注；也能扫描最近 60 天短信（不用 AI，短信原文不出手机；需要在设置里手动开启，三星等手机要先在「应用信息」里允许受限设置）
- **额度保护**：按距起飞时间自适应刷新、每日调用上限、天气每天缓存
- **自动更新**（安卓）：新版放进 Google Drive 安装包文件夹，云端转发下载，手机有新版就通知，点一下装上（核对签名，不用公开分享）
- **桌面小组件**：小 / 中 / 大三种尺寸，一眼看清下一班飞机（详见下方）

## 桌面小组件

![FlightDesk 桌面小组件：小、中、大三种尺寸，覆盖计划、登机、延误、飞行中、已到达、取消等状态](docs/widgets.webp)

- **三种尺寸**：小号看一班的核心信息；中号加上航司、航站楼和飞行时长；大号再列出其他关注的航班（状态、登机口、延误一行看完）
- **背景跟着航班走**：按起飞时段切换白天 / 夜间 / 清晨场景，国内线是城市天际线，洲际线是地球弧线
- **航线类型标签**：国内、地区、国际、洲际，洲际航班还会标出飞行时长和时差（如 `11h40m · -8h`）
- **状态一目了然**：计划、登机中、延误、飞行中、已到达、取消，各有颜色和图标
- **延误**：原定时间划掉，新时间和"晚 35 分"用黄色标出；第二天到达标 `+1`
- **倒计时**：起飞前显示登机口和"距起飞 1 小时 17 分钟"，飞行中显示"已飞 56%"进度线和剩余时间，落地后显示行李转盘
- **取消**：航班号和时间整体划掉、变灰
- **Mac 和安卓都有**：Mac 是 WidgetKit 小组件；安卓在小组件列表里有"下一班 · 小 / 中 / 大"三个入口（2×2 / 4×2 / 4×4），放上桌面后都能自由缩放，内容按实际尺寸自适应。两端共用同一套背景图和配色（`mac/FlightDesk/design/widget/`）

## 目录
| 目录 | 是什么 |
|---|---|
| `mac/FlightDesk/` | SwiftUI Mac app（菜单栏 + 主窗口），`swift build` / `scripts/build-app.sh` |
| `mac/FlightDesk/gmail-import/` | Gmail 导入脚本（Apps Script）和解析测试 |
| `cloud/flightdesk-worker/` | Cloudflare Worker + D1：关注列表、定时检查、推送、API |

## 快速开始
1. 在 [飞常准 AI 开放平台](https://mcp.variflight.com) 注册，创建 API key（新用户送 ¥50，查一次航班 ¥0.5）
2. 部署云端：见 [`cloud/flightdesk-worker/README.md`](cloud/flightdesk-worker/README.md)
3. 手机装 Google Play 版 ntfy，订阅你的频道
4. 打包 Mac app：`cd mac/FlightDesk && ./scripts/build-app.sh`，在设置里填云端地址和口令
5. （可选）Gmail 导入：见 [`mac/FlightDesk/gmail-import/README.md`](mac/FlightDesk/gmail-import/README.md)

没有 API key 也能打开 Mac app 看演示数据。

## 状态
- Mac app、云端、Gmail 导入：可用
- 桌面小组件：Mac（`Sources/FlightDeskWidget`）和安卓（`android/app/.../widget`）都有小 / 中 / 大三种尺寸，可用
- 安卓版（`android/`）：可用，FCM 推送 + ntfy 备份、起飞前常驻通知、桌面小组件、短信导入

## 测试
```bash
cd mac/FlightDesk && swift test                 # 解析、变化检测、刷新间隔、日期输入
cd mac/FlightDesk/gmail-import && node test-parse.js   # 邮件解析
```

## 说明
个人项目，与飞常准、航旅纵横无关联。航班数据版权归数据提供方所有。
