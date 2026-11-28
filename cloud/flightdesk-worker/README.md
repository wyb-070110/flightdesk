# FlightDesk 云端（Cloudflare Worker + D1）

地址：`npx wrangler deploy` 输出的 `https://flightdesk.<你的子域>.workers.dev`
口令：部署时自己生成（见下方"第一次部署"），只存在你本机和 Cloudflare 机密里

## 它做什么
- 存关注列表、轨迹、邮件待确认（D1 数据库 `flightdesk`）
- 每 5 分钟定时任务：按距起飞时间决定要不要查飞常准
  （>24h 每 6 小时；4–24h 每小时；4h 内和飞行中每 `POLL_MINUTES` 分钟；到达后 1 小时内继续等行李转盘）
- 状态 / 登机口 / 值机柜台 / 行李转盘 / 预计时间 / 前序航班有变化 → 推 ntfy 到手机
- 每天调用飞常准不超过 `DAILY_CALL_LIMIT` 次（按北京时间算天）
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
npx wrangler deploy                        # 改代码后重新部署
npx wrangler tail                          # 实时看日志
npx wrangler d1 execute flightdesk --remote --command "SELECT id, last_error FROM flights"
```

调整刷新频率或每日上限：改 `wrangler.toml` 里的 `POLL_MINUTES` / `DAILY_CALL_LIMIT`，再 `npx wrangler deploy`。

## 费用（飞常准官方价格）
- 按航班号查询 ¥0.5/次，实时位置 ¥0.1/次，机场天气 ¥0.1/次（云端每个机场每天最多查一次）
- 一个航班的大致消耗：提前一天关注 ≈ 4 次 + 起飞前 4 小时每 10 分钟一次 ≈ 24 次 + 飞行中 → 约 ¥15–20
- 想更省：`POLL_MINUTES = "15"`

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
| GET/POST | /api/mail | 邮件待确认列表 / Gmail 脚本提交 |
| POST | /api/mail/:id/accept 或 /ignore | 关注或忽略 |
| POST | /api/test-push | 测试推送 |

## 本地开发
`.dev.vars` 里放测试用的 `API_TOKEN` / `VARIFLIGHT_KEY` / `VARIFLIGHT_URL`，然后 `npm run dev`。
