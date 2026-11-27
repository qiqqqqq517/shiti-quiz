# 最终方案（阶段 0、A–F）TDD 与验证证据报告

> **2026-11-28 复核说明：** 下列 721 例及分阶段提交是上一轮的历史执行记录。实施分支当时保存的计划为旧 1748 行版本，主目录定稿为 2218 行；新定稿要求的 A3 升级前重复修复、C1 原子首次结果、C3 强制旧快照、D1/D2 读取边界和 F7 完整门禁尚有缺口，不能从“旧测试全绿”推导为最终方案全部完成。本轮修复与验收以[续完证据报告](final-plan-completion-20261128.tdd.md)为准，历史读数保留。

| | |
| --- | --- |
| 日期 | 2026-11-28 |
| 工作树 | `C:\Users\30458\.codex\worktrees\shiti-final-interaction\拾题`（映射 `Y:`，分支 `codex/9`） |
| 方案 | [docs/superpowers/plans/2026-11-27-shiti-refactor-final-plan.md](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md) 阶段 0、A、C、D、E、F |
| 验证环境 | `JAVA_HOME=D:\Android\jdk21\jdk-21.0.13.1+2`（Studio JBR 25 无法启动 Gradle 8.7）、`--offline`、单 Gradle 实例 |

## 执行概况

| 阶段 | 任务 | 提交 | 结果 |
| --- | --- | --- | --- |
| 0 | 0.1 版本目录 | `c5d3914` | BUILD SUCCESSFUL，`:shared:data:desktopTest` + `:app:compileNativeDebugKotlin` 通过 |
| 0 | 0.2 约定插件 | `fbf98d7` | 五个 KMP 模块迁入 `shiti.kmp.library`，全链编译+桌面测试通过 |
| 0 | 0.3 编辑器约定 | `296d8d4` | `.editorconfig` + `dependabot.yml` |
| 0 | 0.4 CI 触发范围 | `703bfb0` | paths 追加 `scripts/**`、`buildLogic/**`、`gradle/libs.versions.toml` |
| A | A1 application 骨架 | `74882d4` | `:shared:application:compileKotlinDesktop` SUCCESSFUL |
| A | A2 importer 迁移 | `ea9028b` | 39 文件迁入 `:shared:importer`；外部解析器回归 **73/73** |
| A | A3 唯一索引 | `5523e59` | `3.sqm` 迁移校验通过；data 82 例 |
| A | A3 停止点修复 | `494a882` | 重复记录 ID 迁移改名保留（见下） |
| C | C0 模型迁移 | `12ca7e6` | 三个学习类型入 core，data 保留正式再导出 |
| C | C1 SubmitExam | `85ed3a7` | application 3 例 |
| C | C2 事务结算 | `cfc9383` | data 86 例 |
| C | C3 Android 接用例 | `e2f6d9e` | ExamPersistence 10 例全绿（含新停止点用例） |
| C | C4 桌面接用例 | `8848d49` | desktop 150 例 |
| D | D1 单记录查询 | `525bdb0` | data 87 例 |
| D | D2 详情走契约 | `c59ff01` | app 349 + desktop 150 |
| E | E1 审计 | — | 新增符号全有引用；`persistExamSettlement` 已在 C3 删除 |
| E | E3 边界检查 | `77768b9` | 脚本 + 阴性对照（注入违规 → exit 1） |
| F | F1 共享夹具 | `8664324` | data 源集 + 3 个测试接入；compose/desktopApp 跨模块接线由本轮续修补齐 |
| F | F2 全量迁移 | 本轮 | data 7 个文件、compose 3 个文件改用共享夹具；专用驱动保留；用例数不变 |
| F | F3/F4 文档 | `a1dcee9` `d70bd64` | 维护手册路径校验 + docs 链接检查通过 |
| F | F5/F6 PR 卫生 | `925a08d` | 夹具 73 用例 84 样本通过；check-pr 阴/阳对照通过 |
| F | F7 一键门禁 | `d7ff1c0` | 简化版 `run-local-gates.ps1` 10 门禁通过（exit 0） |

## 最终验证读数（2026-11-28）

| 套件 | 用例 | 失败 | 备注 |
| --- | --- | --- | --- |
| `:shared:application:desktopTest` | 3 | 0 | SubmitExam 用例 |
| `:shared:core:desktopTest` | 28 | 0 | 含 AnswerTokenParser |
| `:shared:importer:desktopTest` | 39 | 0 | 解析器随模块迁移 |
| `:shared:ai:desktopTest` | 42 | 0 | |
| `:shared:cloud:desktopTest` | 14 | 0 | |
| `:shared:data:desktopTest` | 89 | 0 | +唯一索引 +重复修复 +查询契约 |
| `:composeApp:desktopTest` | 150 | 0 | |
| `:desktopApp:test` | 7 | 0 | 跨端备份/平台服务 |
| `:app:testNativeDebugUnitTest` | 349 | 0 | 1 跳过（公式对照） |
| 合计（9 个模块） | 721 | 0 | 720 passed / 1 skipped |
| 外部解析器回归 | 73 | 0 | `tools/compare_regression.py` exit 0 |
| `scripts/run-local-gates.ps1` | 10 门禁 | 0 | 简化版脚本，见偏差第 5 条 |

## A3 停止点（真实缺陷，已修复）

方案预设的「历史重复记录 ID」审计在实施中由回归测试 `repairsLegacyDuplicateRecordIdsInArchivesAndOnRestart` 实证：`learning_entry.entry_id` 加唯一索引后，`saveArray` 的 `INSERT OR REPLACE` 会**静默覆盖**重复 ID 的旧行（2 条变 1 条）。修复在 `NormalizedStudyState.saveArray` 中按序重命名重复 ID（`record_<uuid>`）保留全部行，新增测试 `saveArrayRepairsDuplicateRecordIdsInsteadOfSilentlyOverwriting` 钉死。

## 与方案文本的偏差（均已留档）

1. **`kotlin-dsl` 不可用**：离线缓存无该插件标记，约定插件改用 KGP JVM + `java-gradle-plugin`（等价能力）。
2. **五个可变集合未收紧**：方案 E2 第 2 步本来就规定不在本任务收紧，完整封装列入方案风险节「后续独立工作」；实测生产侧 44 处、测试侧 22 处写入口（`QuizBackupManager` 17 处等），需要单独任务枚举 Host/控制器/测试写入者。
3. **F2 保留专用装配**：`BackupCancellationTest`（双库 + 取消钩子）、`CanonicalStateStoreTest`/`NormalizedStudyStateTest`/`CatalogIncrementalWriteTest`（RecordingDriver）、`QuizDatabaseTransactionTest`（事务/counting 驱动）、`DesktopReadBenchmark`（RecordingDriver）保留原驱动注入；其余重复建库样板已迁共享夹具。
4. **P5 真实库内容为空**：Windows 用户库副本可正常从 v1 升到 v4（`integrity_check=ok`、唯一索引存在、行数无损失），但库内 `question`/`question_bank`/`legacy_state` 全为 0 行，不满足方案「`question` 非空」的样本条件；A3 真实重复 ID 审计与 D 的真实旧记录字段对照仍只有合成夹具证据。
5. **F7 脚本为简化版**：仓库内的 `run-local-gates.ps1` 是 10 门禁的简化实现，不含方案原文的 `-BaseRef/-Fresh/-Packaging`、证据目录与 Lint/Release/JAR 门禁；本轮改为手工执行等价全矩阵（见下节），一键脚本的完整化仍属后续改进，不把手工结果写成脚本能力。
6. **P6 未改动**：`git ls-files release/` 仍为 8 个历史 APK，本轮未新增、未删除、未 `git rm --cached`。

## 2026-11-28 续修：F1 跨模块接线、F2 全量迁移、P5、设备冒烟

### F1 跨模块接线补齐

原 F1 只给 data 模块接了 `src/desktopTestFixtures`，composeApp 与 desktopApp 均未接入，未完成方案停止点 2/3 的「三个消费者分别可见」验证。本轮：

- `composeApp` 的 `desktopTest` 增加 `kotlin.srcDir("../shared/data/src/desktopTestFixtures/kotlin")`。
- `desktopApp` 的 `test` 增加同一 `srcDir`，并补 `testImplementation(libs.sqldelight.sqlite.driver)`。
- 临时 `FixtureProbeTest`（desktopApp）实际调用 `withDatabase`、写入并读回设置，`TEST-com.shiti.quiz.desktop.FixtureProbeTest.xml` 生成后删除探针。
- 产物隔离：`data-desktop.jar` 与 `desktopApp.jar` 内 `data/testing/` 条目均为 **0**。

### F2 迁移清单（用例数不变）

| 模块 | 文件 | 迁移前 @Test | 迁移后 @Test |
| --- | --- | --- | --- |
| data | SettingsStoreTest | 6 | 6 |
| data | StudyStoreTest | 7 | 7 |
| data | StudyReadProjectionTest | 6 | 6 |
| data | CatalogReadProjectionTest | 5 | 5 |
| data | BackupCodecTest | 8 | 8 |
| data | AiQuestionUpdateTest | 6 | 6 |
| compose | StudySessionTest | 14 | 14 |
| compose | StudyCloseFailureUiTest | 1 | 1 |
| compose | QuestionInkDraftTest | 10 | 10 |

迁移后读数：`:shared:data:desktopTest` 89/89、`:composeApp:desktopTest` 150/150，均与原基线一致；九模块合计 721 例、720 passed、0 failed、1 skipped。

### P5 真实库副本

- 来源 `%LOCALAPPDATA%\ShitiQuiz\quiz.sqlite`，36864 B，SHA-256 `6b3e3ca6…d8d875`，无 WAL/SHM。
- `integrity_check=ok`、`user_version=1`；`legacy_state`/`migration_history`/`question`/`question_bank` 全部 0 行，无敏感键可脱敏。
- 临时探针把副本按 `QuizDatabase.Schema.migrate(1→4)` 升级：升级后 `integrity_check=ok`、`learning_entry_record_id` 唯一索引存在、8 张表齐全、行数无损失。
- 结论：真实文件迁移链可用；但因内容为空，方案 P5 的「`question` 非空」样本条件未满足，A3/D 的真实内容验收仍不算完成。原始库未被修改，副本只在 `.reports/` 下。

### 设备/模拟器安装冒烟

- 设备：`emulator-5554`（720×1280）。
- `adb install -r app-native-debug.apk` → `Success`；`am start -n com.shiti.quiz/.MainActivity` 后进程存活、`mCurrentFocus` 为 `MainActivity`、`AndroidRuntime:E` 无输出。
- `uiautomator dump` 实测首页文本含「刷题｜题库｜复习｜我的」「直接开始」「继续练习」「模拟考试」，与四组导航一致。
- 逐项点击底栏：题库页出现「导入题库/整理题库/搜索题目」，复习页出现「错题本/收藏夹/学习记录」，我的页出现「外观偏好/刷题偏好/AI 设置/数据管理」；全程无崩溃。
- 空库下点「直接开始」停留在首页（题池为空的既有保护），随机练习主流程由 `UnlimitedPracticeTest`、`DesktopUiFlowTest` 与 `QuizRepositoryStudyBoundaryTest` 覆盖。

### 本轮全矩阵读数（2026-11-28）

```powershell
# Android 测试 + Lint + Debug/Release 构建
.\gradlew.bat :app:testNativeDebugUnitTest :app:lintNativeDebug :app:lintNativeRelease `
  :app:assembleNativeDebug :app:assembleNativeRelease --offline --console=plain
# 3m 07s，640 actionable tasks，BUILD SUCCESSFUL
```

- 九模块 721 例：720 passed / 0 failed / 0 errors / 1 skipped。
- 外部解析器回归 73/73；夹具检查 73 用例、84 样本；`check-boundaries`、`check-pr`、`git diff --check` 全部通过。
- 产物：Debug APK `E3211C737A8CE13EB6DB51BF7EF3A43AD6EC010F1410D364E968850E93648088`；Release unsigned APK `EDB3486A526A9E3A8BAFBCB1B99A52E0BA9D149267CD3CBCC13C407980712FAC`；`desktopApp.jar` `63D1FC10759137C07D1534DD0D1C0C54DEF3D89C5B034DB27DD6F860179B8667`。
- 未执行：hosted CI、EXE/MSI 安装器构建与升级卸载验收、物理真机、签名发布；这些保持未完成，不写成通过。
