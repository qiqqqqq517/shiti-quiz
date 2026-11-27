# 最终重构续完与验收证据（2026-11-28）

本报告接续[最终实施方案](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md)的 2218 行定稿。上一轮 721 例结果见[历史报告](final-refactor-c-to-f-stage.tdd.md)；它与本轮较早的 745 例通过记录均不作为当前代码重新执行的结果。

## 范围与环境

- 实施工作树：`C:\Users\30458\.codex\worktrees\shiti-final-interaction\拾题`，短路径 `Y:\`，分支 `codex/9`。主目录原有续修保持原位。
- 本轮起点：`7ec376d42481592ecd55201783088895e69ac49f`；本轮 delta 比较锚：`78a9101338d87e4c5cff42ff90bfa87dd31ee1ad`。
- 最终门禁采用更宽的调研比较范围：`2728e7858a1925fff5314a9d066fca58016c4382` 至当前实施树，不将此 SHA 称为已完成 P4 的干净提交。
- 沿用 Kotlin 1.9.24 / AGP 8.5.2 / Gradle 8.7 / SQLDelight 2.0.2；JDK `D:\Android\jdk21\jdk-21.0.13.1+2`，SDK `D:\Android\SDK`，PowerShell 7.7.0。所有 Gradle 从 `Y:\apps\android` 串行执行。
- 目标：补齐 A3/C1/C2/C3/D1/D2/E1/E3/F5/F7，维护 R1 入口、R2 消费者迁移、R3 旧数据兼容、R4 原有测试行为。

## 基线与历史证据归属

| 锚点或载体 | 实际含义 | 不能推导的结论 |
| --- | --- | --- |
| `2728e7858a1925fff5314a9d066fca58016c4382` | 方案调研时 main 起点；当时另有大量 dirty 续修。本轮作为保守的完整变更比较范围 | 该纯提交已通过 P4 |
| 原目录的 `source-manifest.json` 与 `verification-summary.json` | 2026-11-27 18:58 对 `D:\tmp\shiti-base-4uu12p72` 的 dirty 源码快照；清单 1212 项，历史 XML 汇总 678 total / 677 passed / 1 skipped | 已绑定后续某个完整提交的基线验证 |
| `2c67354ea05cd1160c10e2db24898e49a8e91f3c` | 后续续修提交；经 Git 规范化对比上述快照，1205 项相同、7 项不同，另有 5 个新路径 | 旧快照完整测试可直接归为该提交已验 |
| `78a9101338d87e4c5cff42ff90bfa87dd31ee1ad` | 上一轮 F7 实施完成点；本轮较早的 delta 门禁使用它 | 正式重构前 P4；该提交中 application/importer 已存在 |
| `20261128-030821-eb5955` | `HEAD=7ec376d` / `BaseRef=78a9101` 的真实 Passed：745 total / 744 passed / 1 skipped，全部模块 reusedXml=0 | 覆盖其后新增测试与修复 |
| `20261128-032540-ec2c9e` | `HEAD=59f3e13` / `BaseRef=2728e78` 为 Failed；Android 62 个 XML 来自旧结果 | 可沿用上一 run 的成功与新鲜度 |

当前实施树的 `.reports/drafts/refactor-baseline/baseline-sha.txt` 内容为 `2728e7858a1925fff5314a9d066fca58016c4382`，文件 SHA-256 为 `A166A7C64BCA7D7D1335E8BE7D8D583294FF5F905C1495994EC4BC49E7643805`。早期记录的文件 SHA-256 `90612D330F03FA19FAB49E991E47536D613297085E0B18A2CECBA921BC79978B` 精确对应 `78a9101` 完整 SHA 加 LF；两者是不同内容，不能视为同一固定 P4。保留这项来源差异，不倒填或覆盖历史验证。实施树缺少完整原 P4 套件，P4 的提交绑定与前置验收不能补称完成。

## 门禁自身验证

| 验证对象 | 实际命令 | 结果 |
| --- | --- | --- |
| F7 控制流与证据防假绿 | `python scripts/tests/test_local_gates.py` | 19 tests / 19 passed，59.272 秒 |
| E3/F5 变更范围与只读性 | `pwsh -NoProfile -File scripts/tests/changed-gates.Tests.ps1 -ReportPath .reports/drafts/refactor-review-20261128/changed-gates.json` | 45 cases / 45 passed，0 failed |

隔离测试使用临时 Git 仓与 stub Gradle，验证参数、失败传播、XML/产物检查、中文空格路径、索引和工作树范围。它们不计入产品 Kotlin 测试，也不作为真实编译证据。

## RED 与修复映射

第一次 Fresh 全矩阵使用 `BaseRef=78a9101`，证据目录为 `.reports/drafts/refactor-validation/20261128-021529-6568b2`。夹具完整性、PR 卫生、边界和 Gradle 配置通过；data 94 例中 3 例失败，脚本退出非零并保留 Failed 状态。

| 方案任务 | 有效 RED | 验证目标 |
| --- | --- | --- |
| A3 升级前无损修复 | `migrationFromVersionThreeRepairsDuplicateNormalizedRecordIdsAndPreservesRows`：`SQLITE_CONSTRAINT_UNIQUE` | v3 重复历史记录升级成功，所有行及未知字段保留；真实工厂失败后 user_version 与数据回滚，重开可重试 |
| A3 稳定历史 ID | `saveArrayRepairsDuplicateRecordIdsDeterministicallyWithoutDroppingPayload`：重复导入产生不同随机 ID | 相同原始历史数组在同一库反复保存得到稳定、无碰撞 ID |
| A3 分区约束 | `recordIdUniqueIndexIsLimitedToStudyRecords`：收藏重复语义变化 | 唯一索引仅约束学习记录 |
| A3 NUL 与极大后缀 | `a3-nul-red.log`：10 例 / 2 失败，其中 NUL ID 为唯一冲突；另一项为测试错误读取固定索引 title 列 | 长度/HEX 保留 NUL 后完整字节；Long 边界与超长数字不转 REAL 或回绕；标题按 payload 对账 |
| A3 跨路径一致性 | `a3-cross-path-collision-red.log`：11 例 / 1 失败，原始 ID 占用首选 HEX fallback 时 SQL 与 saveArray 产生不同冲突尾 | 迁移、fresh saveArray、迁移库重复重放同一旧数组使用一致 first-free `#collision-N` |
| C3 事务版本 | `successfulDirectTransactionAdvancesTheRevisionForSubsequentContentWrites` 断言失败 | 提交后失效内容缓存；失败不推进版本 |
| C3 三键真实观测 | `settlementRemovesTheDraftAtomicallyAndFailedWritesRemainRestartable`：记录 payload 为 null | before/after hook 在同一真实事务中观察记录、错题的实际 payload，以及草稿删除的 null |
| C3 迟到快照与实际 COMMIT | `android-c3-contract-red-final.log`：42 例 / 2 失败 | 低 epoch 不能覆盖高 epoch pending；延迟外键错误必须来自 driver COMMIT |
| C3 提交失败后的恢复 | 去人工 FK 预检后，42 例 / 1 失败；COMMIT 来源断言通过，但仍读到失败答卷 | 同时恢复 Android native 事务与 SQLDelight ThreadLocal，原子回滚并允许原用例重试 |
| C3 排空失败 | `android-c3-driver-and-drain-red.log`：43 例 / 2 失败，新增孤立 stale 排空失败后事务体仍执行 | `flush=false` 时 direct transact 不开始 body；保留失败通知，后续显式重试可成功 |
| C3 队列实际 COMMIT | `android-c3-queued-commit-red.log`：44 例 / 1 失败；direct 提交恢复与 drain 已过，新增队列用例在 raw record 回滚断言失败 | 内容、设置、迁移与 direct 的实际事务外沿统一恢复；失败保留 pending，revision/epoch/onCommitted 不推进，原 pending 显式重试后可重启读回 |
| D2 查询注入 | `host-red.log`：Compose 页面仍接收 SqlStudyQueries，Android 缺少字段适配 | 宿主注入 GetStudyRecord；逐字段适配 native 类型；错误、缺失与重试分离 |

Android 提交故障使用 SQLite `DEFERRABLE INITIALLY DEFERRED` 外键：INSERT 和 after-write 先完成，真实 COMMIT 再报错。已移除会掩盖此路径的 `foreign_key_check` 人工预检。API 28 与 SQLDelight 2.0.2 的实际字节码确认：COMMIT 抛错时 Android Java 事务栈已弹出，SQLDelight 的 ThreadLocal 尚未复位；裸 `ROLLBACK` 被 framework 当作 Java endTransaction 再次执行，不能恢复 native 事务。修复采用稳定 SqlDriver 代理，在串行线程重开同一数据库，关闭异常连接回滚未提交数据，并丢弃残留 ThreadLocal。最终执行结果以完整矩阵为准。

SQLDelight 的 `sqlite_3_18` 解析器不接受本轮最初尝试的窗口函数；迁移使用兼容语法。fallback 使用完整长度前缀，NUL 路径使用 UTF-8 字节数和大写 HEX；原 payload 不在 SQL 中改写。读取时以规范 entry_id 覆盖旧 payload ID，保留其他字段。

## R1–R4 对账

- R1：Android 四组底栏为刷题、题库、复习、我的，原 Practice/Import 等枚举与子页保留；错题、收藏、学习记录进入复习组，详情返回原列表。桌面原 AppPage 全保留并归属四组。对应 `RouteSnapshotCompatibilityTest`、`DesktopUiFlowTest`、`StudyCloseFailureUiTest` 及详情重试测试。
- R2：迁出的 StudyRecord / StudyRecordSummary / StudyAnswerResult 统一改为 core 引用；`persistExamSettlement` 已退役，无新过渡 typealias。五个既有兼容别名保留真实消费者：data WrongEntry 供 CollectionsWorkspace/SmartReviewSelection；native WrongQuestionEntry/WrongStatus 供 WrongBookScreen 与 session/repository；Compose ImportedContent/ExtractedImportImage 供文档识别、草稿、编辑和导入。对应 SmartReviewSelectionTest、QuizRepositoryStudyBoundaryTest、QuizRepositorySettingsPersistenceTest、AiImportPreparationTest、DocumentReviewEditingTest、DocumentRecognitionDraftTest。
- R3：手写旧路由字符串、旧 progressMap、JSON/SQLite 历史迁移及 opaque/损坏分区回归保留。迁移测试对全部非 entry_id 列对账，包含未知字段、原答案、元数据和收藏重复语义。真实非空旧库内容级证明仍缺。
- R4：原九项 Android 考试持久化测试与辅助故障注入在本轮无删除、无减弱；相对已验历史快照对应的 blob `a975bbc09d33f55e5fc184cb404a59651678451e`，仅新增集成测试、import 和四条实际 payload 断言。原 `droppedWrites == 1`、失败后答案/固定 ID 不变、after-write 确实抛错、重启恢复、错题只增一次与草稿不复活均保留。

原九项行为对应：

| 原测试名称 | 保留的行为 |
| --- | --- |
| anExamCanBeRetriedAfterOneStorageFailure | 单次保存失败可重试，失败次数断言保留 |
| startingExamKeepsPreviousSessionWhenOldDraftCannotBeCleared | 旧草稿清理失败不覆盖原会话 |
| resetExamClearsMemoryEvenWhenDraftDeletionFails | 清理失败仍按原约定重置内存 |
| damagedLearningSectionDoesNotBlockStartup | 损坏学习分区不阻止启动 |
| timeoutKeepsTheOriginalAnswersAndAppliesExamStatisticsOnlyOnceAfterRetry | 超时失败保留原答案，重试只结算一次 |
| failedBackupPublicationKeepsTheExamDeadlineAndAllocatedScores | 备份发布失败保留考试期限与分数 |
| unfinishedExamDraftSurvivesProcessRestartWithoutDuplicatingScoring | 草稿重启恢复且不重复计分 |
| successfulBackupRestoreClearsExamDraftBeforeRestart | 成功恢复备份后草稿不复活 |
| settlementRemovesTheDraftAtomicallyAndFailedWritesRemainRestartable | 同事务观察三键，写后故障全回滚，重启后重试一次成功 |

## 最终实跑结果

Fresh run `20261128-045903-ca8ea6` 对应干净受测提交 `0840b9467249fb8d564c4a016c3b4add4d8dc6ec`、`BaseRef=2728e7858a1925fff5314a9d066fca58016c4382`，**整体 Passed，15/15 门禁通过**，退出码 0，耗时 **566.28 秒**。源码清单覆盖 1264 个跟踪文件，逐项字节数及 SHA-256 经独立复核匹配当前源码；清单自身 SHA-256 为 `48A0FE4B2496E811CFCAE01D0E01F58502995C6651B32462FC4AFF8CC4CA6F64`。

九模块共 **755 total / 754 passed / 0 failed / 0 errors / 1 skipped**。133 个 XML 均在本 run 开始后写入，各模块 `reusedXml=0`，`reusedTestTasks=[]`；外部解析器另计 **73/73**。唯一跳过项是既有 `LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting` 的 `assumeTrue(BuildConfig.LATEX_COMPARISON_ENABLED)` 条件，不计为通过。未采集覆盖率数值，不主张达到覆盖率阈值。

| 模块 | 总数 | 通过 | 失败 / 错误 | 跳过 | 本次 XML / 全部 XML |
| --- | ---: | ---: | --- | ---: | --- |
| shared/application | 5 | 5 | 0 / 0 | 0 | 1 / 1 |
| shared/importer | 39 | 39 | 0 / 0 | 0 | 7 / 7 |
| shared/core | 28 | 28 | 0 / 0 | 0 | 4 / 4 |
| shared/data | 101 | 101 | 0 / 0 | 0 | 16 / 16 |
| shared/ai | 42 | 42 | 0 / 0 | 0 | 1 / 1 |
| shared/cloud | 14 | 14 | 0 / 0 | 0 | 2 / 2 |
| composeApp | 151 | 151 | 0 / 0 | 0 | 36 / 36 |
| desktopApp | 7 | 7 | 0 / 0 | 0 | 3 / 3 |
| app（Robolectric/JVM） | 368 | 367 | 0 / 0 | 1 | 63 / 63 |
| **合计** | **755** | **754** | **0 / 0** | **1** | **133 / 133** |

| 门禁 | 状态 | 秒 |
| --- | --- | ---: |
| Environment-and-base | Passed | 0.21 |
| Fixture-integrity | Passed | 0.44 |
| PR-hygiene | Passed | 1.20 |
| Dependency-boundaries | Passed | 16.70 |
| Gradle-configuration | Passed | 14.04 |
| Shared-six-tests | Passed | 36.57 |
| Database-migrations | Passed | 4.56 |
| Compose-and-desktop-tests | Passed | 64.32 |
| Android-tests | Passed | 106.20 |
| Parser-regression | Passed | 10.59 |
| Android-lint-and-builds | Passed | 276.45 |
| Desktop-jar | Passed | 34.15 |
| Artifact-evidence | Passed | 0.08 |
| Whitespace | Passed | 0.56 |
| Test-evidence | Passed | 0.11 |

| 本次新构建产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/native/debug/app-native-debug.apk` | 33972326 | `7FB29D080B1AB341312C70B2C40DDDC36AD36A61AFCAB2D66E35E5045AEC8A28` |
| `app/build/outputs/apk/native/release/app-native-release-unsigned.apk` | 11188384 | `7D64317890A6E9013382989C7D5C756A77CB836A6E31C6083E1D3A1E5DFD6B4B` |
| `desktopApp/build/libs/desktopApp.jar` | 63888 | `E8AEA1D06BBEDEED2CA0510A39942BB5F3B23882B5E7FE1503B7C828979D9904` |

产物路径相对 `apps/android/`。原始证据位于 `.reports/drafts/refactor-validation/20261128-045903-ca8ea6/`：`status.json`、`tests.txt`、15 份门禁日志、`current-source-manifest.json`、三份 `*-sha256.txt` 及解析器逐例输出。Release APK 为 **unsigned**；`Packaging=NotRequested`，未构建或验证 EXE/MSI。构建仍报告现有工具链兼容性、弃用及源码警告，未将构建通过表述为零警告。

本轮本地可实施的 A3/C1/C2/C3/D1/D2/E1/E3/F5/F7 已完成代码、自动回归与复核；真实内容升级和外部验收仍按下节保留。完整矩阵绑定上述受测提交，之后仅补写本报告，不把报告提交冒称为重新执行过矩阵的提交。

### 保留的资源失败记录

Fresh run `20261128-045135-468ee8` 对应干净提交 `444324bb13288cebc39d40c0bf0f3b1fb6580551`、`BaseRef=2728e7858a1925fff5314a9d066fca58016c4382`，**整体 Failed**，耗时 316.83 秒。九模块 755 total / 754 passed / 0 failed / 0 errors / 1 skipped，133 个 XML 全部本次写入且无缓存测试任务，迁移与解析器 73/73 通过；双变体 Lint 与 Release R8 并行时 2 GiB Gradle 堆发生 `JVM garbage collector is thrashing`，守护进程停止。后续产物/完整门禁没有因此通过。

本机约 32 GiB 物理内存、失败后约 10 GiB 可用。提交 `0840b94` 已将工程 Gradle 最大堆调整为 4 GiB，并限制最多 2 个 worker；按新配置从头完成上述 Fresh 重跑，保留这份失败 run，不清缓存或删除旧证据。失败 run 的 `current-source-manifest.json` 绑定 1264 个跟踪文件，SHA-256 为 `DB06C231B099408564A51231ABD90D650EF80ECB22312708B30168853FE18A6F`，不与新配置的来源混用。

完整矩阵前的定向结果：

| 命令范围 | 实际结果 | 证据日志 |
| --- | --- | --- |
| `:shared:data:desktopTest --tests com.shiti.quiz.data.RecordIdUniquenessTest :shared:data:verifyCommonMainQuizDatabaseMigration` | 11 tests / 11 passed；迁移校验、接口生成与 JVM 编译通过；6 秒；提交 `95b60c4` | `a3-cross-path-collision-green.log` |
| `:composeApp:desktopTest --tests com.shiti.quiz.compose.records.RecordsReadFailureUiTest` | 1 test / 1 passed；真实 Compose UI 点击失败提示后重新读取；5 秒 | `compose-record-detail-green.log` |
| `:app:testNativeDebugUnitTest` 定向 AndroidQuizStorageTest / StudySessionSettlementResultTest / QuizRepositoryExamPersistenceTest / StudyRecordUiAdapterTest | 44 tests / 44 passed（27 + 1 + 13 + 3）；真实 direct 与 queued COMMIT 故障均全回滚、原用例和 pending 重试后重启读回；17 秒；提交 `ef25520` | `android-c3-all-writes-green.log` |

以上日志位于 `.reports/drafts/refactor-review-20261128/`，定向成功不能替代九模块完整矩阵。

本次完整矩阵使用以下命令执行，`Fresh` 强制测试及构建重跑，`Offline` 沿用现有离线依赖：

```powershell
pwsh -NoProfile -File Y:\scripts\run-local-gates.ps1 -SourceRoot Y:\ `
  -BaseRef 2728e7858a1925fff5314a9d066fca58016c4382 -Fresh -Offline
```

## 验收边界与保全

- P5 仅取得真实 v1 空库副本；question / question_bank / legacy_state 均为 0 行。非空历史题库/答卷的内容升级对照尚无样本。合成夹具与真实空文件迁移不能替代内容验收；A3/D 真实升级保持未完成。
- hosted CI、物理真机、Windows 安装器安装/升级/卸载、签名发布未由本轮证明。Debug/Release APK 与桌面 JAR 构建不等于这些验收。
- 原 `databases/1.db` 为 36864 B，SHA-256 `820F7059ECB2D11F26ABEED9198E1873043841E2615A2CF3C723712E9EB9EC9A`，与原清单一致；2728、2c、索引与工作树 blob 均为 `7de65fd8285813e71f97c4115adf31e19fbb68f1`。
- 历史 release 八个 APK 的字节数与 SHA-256 逐项匹配原清单，工作树及索引相对 2728 无差异，无新增未跟踪 release 文件。
- 原目录的 dirty 续修与历史证据保持原位；不以源码撤销等同数据库降级，不修改真实库或历史发行物取得绿灯。
