# Hosted CI 后续修复与本地回归 · 2026-11-30

## 基线

发布的产品提交为 `3988601a0017c98185b92f55f5d135e3bf16c7d1`；release main/tag 为 `1578e38f228224d06f8082accb86b4ff2470088e`。Hosted CI run [46274336350](https://github.com/qiqqqqq517/shiti-quiz/actions/runs/46274336350) 在发布时有两个已知失败：可选 RaTeX 对照编译因 `LatexSegment`、`LatexSegmenter`、`formatPlainMathText` 导入路径过时而失败；Linux Compose Desktop 200 项中，`DesktopUiFlowTest.directStartCyclesAndSavesOnlySubmittedAnswers` 在点击选项时等待超时。该 run 的 [完整 DesktopUiFlowTest XML](../../.reports/drafts/ci-repair-20261130/hosted-baseline/apps/android/composeApp/build/test-results/desktopTest/TEST-com.shiti.quiz.compose.DesktopUiFlowTest.xml) 已保存供复核。

本报告记录后续修复分支、本地证据与 Hosted CI 复跑结果，不代表发布产物 `3988601` 被修改，也不改变 `fullAcceptancePassed=false`。

## 修复与回归

| 问题 | 修改 | RED/GREEN 与验证 |
| --- | --- | --- |
| 练习完成失败注入受记录值变化影响，同毫秒完成可令 `study_records` 键未出现在事务写入集合 | 增加 `completionFaultRejectsProgressOnlyTransaction`，使用前置延迟外键约束真实拒绝进度-only COMMIT；专用于完成结算的故障夹具同时匹配普通与背题顺序进度键 | 有效 RED：`native-progress-red-v2` 1 项执行、1 失败，断言“进度-only commit 未命中注入”；GREEN：`native-progress-green-v2` 1/1 通过。整套 Native：`native-full` 460 项，459 通过、1 既有跳过、0 失败、0 错误，77 份 XML。 |
| RaTeX source set 沿用旧 math 包路径 | `LatexSegment`、`LatexSegmenter`、`formatPlainMathText` 导入修为 `com.shiti.quiz.core.text` | `ratex-green` 编译可选 RaTeX variant 并运行 `LatexComparisonBankTest`，1/1 通过。 |
| 直接开始后异步学习数据尚未装载，测试把“题干尚不可见”误判为“当前是题二”，继而等待第二题选项 | 练习自动答题 helper 先等待任一明确题干出现；等待超时诊断打印 matcher description；主流程验证只提交五题后继续到第六道未答题，保存重启后仍只有五题记录。新增 SQLDelight driver 门控测试，夹住首次后台题库查询，并用 Compose 虚拟时钟延迟释放。 | 有效 RED：`ui-first-read-red-v2` 1 项执行、1 失败，XML 等待目标是第二题“六”，同一语义树显示唯一题目为第一题且已答 0。GREEN：`ui-first-read-green-v2` 1/1 通过。完整 `:composeApp:desktopTest`：201/201 通过、0 失败/错误/跳过、46 份 XML。 |

## 可复算回执

- 目标测试每轮的命令、退出码、测试数、XML 路径与 SHA-256 均保存在 [.reports/drafts/ci-repair-20261130](../../.reports/drafts/ci-repair-20261130/) 各独立 run 目录。 Hosted attempt 2 的完整读回回执为 [hosted-receipt.json](../../.reports/drafts/ci-repair-20261130/hosted-final/hosted-receipt.json)，对应 run `46286769233`、head `1eab58a`、7/7 jobs 通过；下载的 `shared-compose-test-results` 与 `latex-comparison-ratex-test-results` 也保存在该目录。
- 所有 Gradle 检查使用 JDK 21.0.13.1、Android API 34，并从 `Y:/apps/android` 映射路径执行；首轮从实体盘 `D:/` 执行触发旧 Kotlin 增量缓存的 roots 不同，未作为测试结果。Native 的首次离线尝试缺少 RaTeX 依赖，测试未执行，也未算作 RED。
- 测试只使用各自隔离的 SQLite/临时数据库；未读取用户真实数据库、未连接物理手机、未调用在线服务。

## Hosted 与正式验收边界

Hosted CI 复跑已完成：run `46286769233` attempt 2 的 7/7 jobs 全部成功；`shared-and-desktop-tests` 的 ComposeApp XML 为 201/201，RaTeX 对照为 1/1，完整 job/test/XML 回执见 `hosted-final/`。该结果只关闭本轮已知 CI 红项，不等于完整正式验收。仍未完成：P5 合法脱敏真实非空旧库迁移及历史答卷核对、物理设备文件选择器 ZIP 往返、精确 Windows 候选安装/升级/卸载与非空 GUI、真实在线 AI/MinerU/WebDAV、代码覆盖率和 Windows Authenticode 可信签名。vivo 先前的停止要求继续有效；不得通过本地或 Hosted 回归、也不得通过 UI 七批路线冲掉上述缺口。
