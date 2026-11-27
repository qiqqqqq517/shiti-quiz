# 最终重构续完与验收证据（2026-11-28）

本报告接续[最终实施方案](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md)的 2218 行定稿。上一轮的 721 例结果保留在[历史报告](final-refactor-c-to-f-stage.tdd.md)，不作为本次重新执行的结果。

## 范围与环境

- 实施工作树：`C:\Users\30458\.codex\worktrees\shiti-final-interaction\拾题`，短路径 `Y:\`，分支 `codex/9`。
- 本轮起点：`7ec376d42481592ecd55201783088895e69ac49f`；固定比较基线：`78a9101338d87e4c5cff42ff90bfa87dd31ee1ad`。
- 使用原有 Kotlin 1.9.24 / AGP 8.5.2 / Gradle 8.7；JDK `D:\Android\jdk21\jdk-21.0.13.1+2`，SDK `D:\Android\SDK`；Gradle 串行执行，保留原工作目录未提交续修。
- 目标：补齐 A3/C1/C2/C3/D1/D2/E1/E3/F5/F7，维护 R1 入口、R2 消费者迁移、R3 旧数据兼容、R4 原有测试行为。

## 门禁自身验证

| 验证对象 | 实际命令 | 结果 |
| --- | --- | --- |
| F7 控制流与证据防假绿 | `python scripts/tests/test_local_gates.py` | 19 tests / 19 passed，59.272 秒 |
| E3/F5 变更范围与只读性 | `pwsh -NoProfile -File scripts/tests/changed-gates.Tests.ps1 -ReportPath .reports/drafts/refactor-review-20261128/changed-gates.json` | 45 cases / 45 passed，0 failed |

隔离测试使用临时 Git 仓与 stub Gradle，证明参数、失败传播、XML/产物检查、中文空格路径、索引及工作树范围等控制流；不把 stub 结果当作真实 Kotlin 编译或产品测试。

## RED 与修复映射

第一次 Fresh 全矩阵执行：

```powershell
pwsh -NoProfile -File Y:\scripts\run-local-gates.ps1 -SourceRoot Y:\ `
  -BaseRef 78a9101338d87e4c5cff42ff90bfa87dd31ee1ad -Fresh -Offline
```

证据目录：`.reports/drafts/refactor-validation/20261128-021529-6568b2`。夹具完整性、PR 卫生、边界和 Gradle 配置均通过；data 94 例中 3 例失败，脚本退出非零且保留 Failed 状态，没有继续报告全部通过。

| 方案任务 | 有效 RED | 验证目标 |
| --- | --- | --- |
| A3 升级前无损修复 | `migrationFromVersionThreeRepairsDuplicateNormalizedRecordIdsAndPreservesRows`：`SQLITE_CONSTRAINT_UNIQUE` | v3 历史重复记录升级成功，所有记录与未知字段可恢复 |
| A3 稳定历史 ID | `saveArrayRepairsDuplicateRecordIdsDeterministicallyWithoutDroppingPayload`：两次导入生成不同随机 ID | 同一历史内容重复导入产生稳定、无碰撞 ID |
| A3 分区约束 | `recordIdUniqueIndexIsLimitedToStudyRecords`：收藏预期 2 条实际少于 2 条 | 唯一索引只约束学习记录，不改变其他集合重复语义 |
| C3 事务版本 | `successfulDirectTransactionAdvancesTheRevisionForSubsequentContentWrites`：`AndroidQuizStorageTest.kt:434` 断言失败 | 仅实际提交成功后更新 contentRevision，旧内容缓存不误判为最新 |
| C3 三键真实观测 | `settlementRemovesTheDraftAtomicallyAndFailedWritesRemainRestartable`：`QuizRepositoryExamPersistenceTest.kt:386`，记录 payload 为 null | before/after hook 在同一真实事务中观察实际分区，记录/错题提供真实 payload，草稿删除为 null |
| D2 查询注入 | `host-red.log`：Compose 测试要求 GetStudyRecord，而页面仍接收 SqlStudyQueries；Android 缺少两个字段适配函数 | 两端宿主注入应用查询，逐字段适配 Android 类型，错误、缺失与重试分开处理 |

C3 运行时 RED 命令：

```powershell
.\gradlew.bat :app:testNativeDebugUnitTest `
  --tests com.shiti.quiz.data.AndroidQuizStorageTest `
  --tests com.shiti.quiz.state.QuizRepositoryExamPersistenceTest --offline --console=plain
```

实际执行 31 tests / 2 failed，编译成功，两个失败均为上述目标断言。日志：`.reports/drafts/refactor-review-20261128/c3-red.log`。保留原有 before/after 故障注入、事务内三项写入观测、回滚与重启重试断言，并增加 payload 内容断言，未以减弱测试换取通过。

新增实际提交失败回归使用 SQLite `DEFERRABLE INITIALLY DEFERRED` 外键：INSERT 与 after-write hook 均先执行，错误由实际 COMMIT 触发；验证记录/错题/草稿全部回滚、失败不增版本、重试成功及重开数据库后仅保留一份结果。此项的最终执行结果随下节实跑记录填写。

## 最终实跑结果

待完成修复后，从同一源根重新运行完整 Fresh 矩阵并填入本节；本节当前不主张验收通过。

## 验收边界

- P5 当前只有空的真实历史库副本，非空历史题库/记录的内容级升级对照尚无样本。合成夹具与真实空文件升级不能代替此项。
- 本地矩阵验证范围以实际命令和结果为准；hosted CI、物理真机、Windows 安装器安装/升级/卸载、签名发布不因本地构建成功而算作通过。
- 原始 `databases/1.db` 与历史 `release/` 产物保持保全，最终以源树指纹对账。
