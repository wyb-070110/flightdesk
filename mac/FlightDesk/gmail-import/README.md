# Gmail 航班自动导入 · 部署步骤（约 3 分钟）

脚本跑在你自己的 Google 账号里，不用 AI。找到的航班交给 FlightDesk 云端（Cloudflare Worker），
由云端去重、推送到手机、出现在 Mac / 安卓 app 的"邮件里发现的航班"里等你确认。

1. 打开 https://script.google.com/home → **新建项目**，项目名改成 `FlightDesk 邮件导入`。
2. 把编辑器里默认的 `Code.gs` 内容全部删掉，粘贴本目录 `Code.gs` 的全部内容。
3. 把顶部 `WORKER_URL` 填成你的云端地址，`API_TOKEN` 填成云端口令（部署云端时自己生成的那串，见 `cloud/flightdesk-worker/README.md`）。
4. 保存（⌘S）。函数下拉框选 **setup** → 点 **运行**。
   第一次会弹出 Google 授权：选你的账号 →"高级"→"转至 FlightDesk 邮件导入（不安全）"→ 允许。
   这是因为脚本是你自己的、没经过 Google 审核；它需要"读 Gmail、加标签、访问外部网址"三项权限。
5. 执行日志里出现"设置完成"就好了。之后每 10 分钟自动扫描。

不需要"部署为网页应用"。

## 测试解析规则
```bash
node test-parse.js
```

## 识别方式
- 优先读邮件里的 schema.org `FlightReservation` 结构化数据（多数航司/OTA 都有，Gmail 顶部的航班卡片就是用它生成的）。
- 没有时按规则找"航班号 + 300 字以内最近的日期"，航班号必须是常见航司二字码开头，起降机场按 `PVG → AKL`、`(PVG) … (AKL)` 识别。
- 云端提交失败时不会给邮件打标签，下次会重试。
- 识别不出的邮件可以发给我（打码姓名证件号），我来加规则。
