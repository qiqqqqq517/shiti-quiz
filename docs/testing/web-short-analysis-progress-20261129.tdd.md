# Web 简答题 AI 保存进度回归证据

基线：`84d5e45944b22dd38ecfe35fb0a03307da529754`。独立分支：`fix-web-short-analysis-progress`。RED 检查点：`4dfd1b50a6b596bdbd07a7cb6b91e5f93335027a`。

## 保证与实现

正常点击简答题“看答案”仍创建并持久化练习进度。AI 保存只更新解析并刷新未自评简答题的反馈区，不刷新进度时间戳，不改答案、计数、记录或位置，保留自评按钮。

[产品代码](../../apps/web/app.js)仅改两处：`showSubjectiveFeedback` 增加默认开启的 `persistProgress` 选项；AI 保存后的调用显式传入 `{persistProgress:false}`。正常提交、揭晓、自评的调用保留默认行为。[用例](../../test/web-ai-practice/cases.cjs)增加正常揭晓进度条目存在及已落入 localStorage 的断言。[harness](../../test/web-ai-practice/harness.cjs)无改动，进度 `updatedAt` 继续参与严格比较。

## RED

父冻结树既有结果为 24 passed / 1 failed / exit 1；失败用例为 `short-answer-reveal-path-unaffected-by-ai`。原始文件位于父目录 `D:/01项目/拾题/.reports/drafts/external-acceptance-20261129/web-ai-existing-driver/business.stdout.jsonl`，SHA-256 为 `61a023b720f1c4562e35c25ba67ca40b6e2ec22b7ec2651e0fcd78952e5063ff`。

本独立树在修改产品代码前，运行补强正常揭晓断言的同一用例，结果 0 passed / 1 failed / exit 1。失败仍来自原 `assertOnlyAnalysis`：进度 `updatedAt` 从 `2026-11-29T04:41:23.785Z` 变为 `2026-11-29T04:41:23.868Z`，新增正常揭晓断言已先通过。时间范围：2026-11-29T04:41:21.7483446Z 至 04:41:24.2147563Z。

原始证据：[RED stdout](../../.reports/drafts/web-short-analysis-progress-20261129/red-single.stdout.jsonl)、[RED stderr](../../.reports/drafts/web-short-analysis-progress-20261129/red-single.stderr.log)。

## GREEN 与实际命令

复用既有 Playwright Core 1.65.1 导入适配和已安装 Edge，不安装依赖。适配副本由自身位置绑定当前 worktree 的 harness；stdout 的 webRoot 与 stderr 的 originalHarness 均指向独立树。

```powershell
& 'C:/Users/30458/.dsh/dsh-runtimes/dsh-next-primary-runtime/dependencies/node/bin/node.exe' -r './.reports/drafts/external-acceptance-20261129/web-ai-existing-driver/existing-playwright.cjs' './test/web-ai-practice/runner.cjs' --executable-path 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' --timeout 15000 --filter 'short-answer-reveal-path-unaffected-by-ai'
& 'C:/Users/30458/.dsh/dsh-runtimes/dsh-next-primary-runtime/dependencies/node/bin/node.exe' -r './.reports/drafts/external-acceptance-20261129/web-ai-existing-driver/existing-playwright.cjs' './test/web-ai-practice/runner.cjs' --executable-path 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' --timeout 15000
```

| 保证 | 类型 | 结果 | 原始证据 |
|---|---|---|---|
| 正常揭晓仍创建并持久化进度；AI 保存不改进度、答案、计数或位置；保存后可自评 | 同一单例 E2E | 1 passed / 0 failed / exit 0 | [单例 stdout](../../.reports/drafts/web-short-analysis-progress-20261129/green-single.stdout.jsonl) |
| 既有按需生成、追问、切题、迟到响应、配额回滚、富解析、多空和简答三路径均保持通过 | 完整 E2E | 25 passed / 0 failed / exit 0 | [完整 stdout](../../.reports/drafts/web-short-analysis-progress-20261129/green-full.stdout.jsonl) |
| 产品与用例语法有效；无空白错误 | Node --check / git diff --check | exit 0 | 本次执行回执及源码指纹见下 |

单例 GREEN：2026-11-29T04:42:47.5931159Z 至 04:42:49.8226745Z，runner 耗时 1728ms。完整 GREEN：2026-11-29T04:43:06.2796883Z 至 04:43:24.4284256Z，runner 耗时 17642ms，25 项的 blockedRequests、pageErrors、mockViolations 均为空。

[完整机器回执](../../.reports/drafts/web-short-analysis-progress-20261129/verification-receipt.json)保存每次实际 argv、时间、结果、源码及日志 SHA-256。完整 GREEN stdout SHA-256：`3ba8a87419b4b9d0684bf5cdc1380ba985a1c743653c1f3da65282b8b6652f10`。

## 边界与保全

仅用合成题库、假密钥、loopback 静态服务及路由 mock，不调用真实账户。无 Gradle、安装、push 或 merge。父冻结树 HEAD 仍为基线，跟踪工作树 clean；父产品、测试和原 RED 指纹未改。尚未整合或改变父产物。

原始新日志和复制的适配器为 Git 忽略的本地审查工件，保留在独立 worktree；源码检查点提交用例、最小修复和本证据索引。适配器输出中的 `productOrTestFilesChanged=false` 仅描述其导入适配动作，本任务明确修改产品与测试文件。

该 E2E runner 不采集行/分支覆盖率，因此不声称 80% 覆盖或双端正式验收完成。若后续 squash，需保留本文中的 RED/GREEN 结果与原始日志供追溯。
