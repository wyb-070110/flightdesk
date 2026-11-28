# FlightDesk ✈️

一个自用的轻量航班助手：Mac 菜单栏 app + Cloudflare 云端，数据来自飞常准官方接口。
做它是因为飞常准、航旅纵横在没有国内推送通道的安卓手机（比如三星）上，app 休眠后就收不到航班变化通知。

## 功能
- **查航班**：按航班号或航线、按出发地当地日期查询
- **航班详情**：计划 / 预计 / 实际时间、延误、值机柜台、登机口、行李转盘、航站楼、机型机号、准点率、共享航班、前序航班、起降机场天气
- **地图**：大圆航线、实时位置、飞过的轨迹
- **云端盯航班**：Cloudflare Worker 每 5 分钟检查，状态有变化就通过 [ntfy](https://ntfy.sh) 推到手机（走 FCM，休眠也能收到）；Mac 关机也不影响
- **Gmail 自动导入**：Google Apps Script 扫描出票邮件，找到的航班等你一键确认（不用 AI，邮件正文不离开 Google）
- **额度保护**：按距起飞时间自适应刷新、每日调用上限、天气每天缓存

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
- 桌面小组件（`Sources/FlightDeskWidget`）：开发中，目前 `build-app.sh` 的小组件步骤编译不过；主 app 用 `swift build -c release` 单独编译不受影响
- 安卓版：计划中

## 测试
```bash
cd mac/FlightDesk && swift test                 # 解析、变化检测、刷新间隔、日期输入
cd mac/FlightDesk/gmail-import && node test-parse.js   # 邮件解析
```

## 说明
个人项目，与飞常准、航旅纵横无关联。航班数据版权归数据提供方所有。
