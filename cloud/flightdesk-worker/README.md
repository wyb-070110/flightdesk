# FlightDesk 云端（Cloudflare Worker + D1）

地址：`npx wrangler deploy` 输出的 `https://flightdesk.<你的子域>.workers.dev`
口令：部署时自己生成（见下方"第一次部署"），只存在你本机和 Cloudflare 机密里

## 它做什么
- 存关注列表、轨迹、邮件待确认（D1 数据库 `flightdesk`）
- 每 5 分钟定时任务：按距起飞时间决定要不要查飞常准
  （>7 天每 3 天 1 次；1–7 天每 12 小时；3–24h 每 6 小时；最后 3 小时每 `POLL_MINUTES`=30 分钟；
  飞行中不查，到预计落地时间再查；落地后每 20 分钟等行李转盘，转盘出来或 1 小时后停止。一班国内航班约 12 次 ≈ ¥6）
- 落地时只推一条**落地摘要**（实际到达时间、行李转盘、关注列表里的下一班/转机）；
  FCM 消息保留 24 小时、同一航班只留最新一条——飞行中手机没网，落地联网后收到的就是这一条
- 状态 / 登机口 / 值机柜台 / 行李转盘 / 预计时间 / 前序航班有变化 → 推 ntfy 到手机，同时通过 FCM 推到 FlightDesk 安卓 app（配置了的话）
- 每天调用飞常准不超过 `DAILY_CALL_LIMIT` 次（按北京时间算天）
- **两个数据源结合省钱**（可选）：配了 FlightAware AeroAPI key（`AEROAPI_KEY`，Personal 套餐每月 $5 免费）后，
  日常刷新（远期确认时刻没变、状态、延误、起降时间、飞行中位置）都走 FlightAware；
  飞常准（¥0.5/次）只在需要细节时调用：起飞前 3 小时内每小时一次（值机柜台 / 登机口），落地后等行李转盘，
  以及 FlightAware 查不到 / 时刻变了的时候。FlightAware 每月花费上限 `AEROAPI_MONTHLY_BUDGET`（默认 $4.5），超了自动退回飞常准。
  没配 key 时行为和以前一样，全部走飞常准
- Mac / 安卓 / Gmail 脚本都通过 `/api/*` 读写（`Authorization: Bearer <口令>`）

## 第一次部署
```bash
npm install
npx wrangler login
npx wrangler d1 create flightdesk                 # 记下输出的 database_id
cp wrangler.example.toml wrangler.toml            # 把 database_id 填进去
npx wrangler d1 execute flightdesk --remote --file=schema.sql
npx wrangler deploy                               # 记下输出的地址
openssl rand -hex 24 > ../api-token.txt           # 生成口令（不要提交）
npx wrangler secret put API_TOKEN < ../api-token.txt
npx wrangler secret put NTFY_TOPIC                # 你的 ntfy 频道名
npx wrangler secret put VARIFLIGHT_KEY            # 飞常准 API key
```
然后在 Mac app 设置 → 云端，填地址和口令。

## 常用命令（在本目录运行）
```bash
npx wrangler secret put VARIFLIGHT_KEY     # 填飞常准 API key（会提示你粘贴，不会显示在屏幕上）
npx wrangler secret put AEROAPI_KEY        # 可选：FlightAware AeroAPI key（Personal 套餐），日常刷新改走它
npx wrangler deploy                        # 改代码后重新部署
npx wrangler tail                          # 实时看日志
npx wrangler d1 execute flightdesk --remote --command "SELECT id, last_error FROM flights"
```

调整刷新频率或每日上限：改 `wrangler.toml` 里的 `POLL_MINUTES` / `DAILY_CALL_LIMIT`，再 `npx wrangler deploy`。

## 费用（飞常准官方价格）
- 按航班号查询 ¥0.5/次，实时位置 ¥0.1/次，机场天气 ¥0.1/次（云端每个机场每天最多查一次）
- 一班 2 小时国内航班的大致消耗：提前 ≈ 2 次 + 3–24h ≈ 7 次 + 最后 3 小时 ≈ 12 次 + 飞行中 ≈ 4 次（+位置）+ 等转盘 ≈ 3 次
  ≈ 28 次 ≈ **¥14**（以前的节奏约 ¥34）
- 飞常准充值有 4 倍赠送积分（30 天有效），充值后折合每次约 ¥0.125，一班约 ¥3.5

## API
| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /health | 不需要口令 |
| GET | /api/status | 额度、上次定时任务 |
| GET | /api/flights | 关注列表 |
| POST | /api/flights | `{flight: {...}}` 直接存，或 `{flightNo, date, dep?}` 由云端查询 |
| DELETE | /api/flights/:id | 取消关注 |
| POST | /api/flights/:id/refresh | 立即刷新 |
| GET | /api/search?fnum=&date= 或 ?dep=&arr=&date= | 查询 |
| GET | /api/weather?airport= | 未来 3 天天气（每天缓存） |
| GET/POST | /api/mail | 待确认列表 / Gmail 脚本和安卓短信提交（默认直接关注，`AUTO_WATCH="false"` 改回等确认） |
| POST | /api/mail/:id/accept 或 /ignore | 关注或忽略 |
| POST | /api/test-push | 测试推送（ntfy + FCM） |
| GET | /api/app/latest | 安卓自动更新：Drive 安装包文件夹里版本号最大的 APK（按文件名 `FlightDesk-v<versionCode>-<versionName>.apk`） |
| GET | /api/app/apk?v= | 下载这个版本的 APK（云端从 Drive 转发） |
| GET | /api/devices | 已注册的安卓设备（token 只显示首尾） |
| POST | /api/devices | `{token, name?, platform?}` 安卓 app 注册 FCM token |
| DELETE | /api/devices/:token | 注销设备 |

## 安卓推送（FCM，可选）
1. 在 Firebase 控制台建项目，添加安卓应用（包名 `app.flightdesk`），`google-services.json` 放到 `android/app/`（已在 .gitignore 里，不要提交）
2. 项目设置 → 服务账号 → 生成新的私钥，下载的 JSON 只存进 Cloudflare 机密，然后删掉本地文件：
   ```bash
   npx wrangler secret put FCM_SERVICE_ACCOUNT < 下载的服务账号.json
   ```
3. 第一次启用要给数据库加 `devices` 表：`npx wrangler d1 execute flightdesk --remote --file=schema.sql`（只会建缺的表）
4. `npx wrangler deploy`，打开安卓 app 后它会自动注册；`GET /api/status` 里 `fcmEnabled: true`、`devices` ≥ 1 就通了

FCM 发的是高优先级纯 data 消息，由安卓 app 自己弹通知并刷新桌面小组件。按 Google 的规则，高优先级消息必须带来用户可见的通知，否则会被降级，所以只在航班有变化时才发。

## 安卓自动更新（可选）
1. Google Cloud 控制台里给 Firebase 项目开启 **Google Drive API**
2. 把放安装包的 Drive 文件夹**只读共享**给 FCM 服务账号（`GET /api/status` 里的 `serviceAccount`），不用公开
3. `wrangler.toml` 里填 `APP_DRIVE_FOLDER = "<文件夹 id>"`，`npx wrangler deploy`
4. 以后发版：把 `FlightDesk-v<versionCode>-<versionName>.apk` 传进这个文件夹即可，手机 6 小时内会收到更新通知

## 本地开发
`.dev.vars` 里放测试用的 `API_TOKEN` / `VARIFLIGHT_KEY` / `VARIFLIGHT_URL`，然后 `npm run dev`。
测试：`npm test`（FCM 签名、消息格式、失效 token 处理，不联网）。
