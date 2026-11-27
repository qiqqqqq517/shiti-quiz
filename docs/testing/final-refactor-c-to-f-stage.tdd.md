# 最终方案（阶段 0、A–F）TDD 与验证证据报告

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
| F | F1 共享夹具 | `8664324` | `desktopTestFixtures` 源集判定通过；3 个新测试改用 |
| F | F3/F4 文档 | `a1dcee9` `d70bd64` | 维护手册路径校验 + docs 链接检查通过 |
| F | F5/F6 PR 卫生 | `925a08d` | 夹具 73 用例 84 样本通过；check-pr 阴/阳对照通过 |
| F | F7 一键门禁 | `d7ff1c0` | `run-local-gates.ps1` 全部门禁通过（exit 0） |

## 最终验证读数（2026-11-28）

| 套件 | 用例 | 失败 | 备注 |
| --- | --- | --- | --- |
| `:shared:application:desktopTest` | 3 | 0 | SubmitExam 用例 |
| `:shared:core:desktopTest` | 28 | 0 | 含 AnswerTokenParser |
| `:shared:importer:desktopTest` | 39 | 0 | 解析器随模块迁移 |
| `:shared:ai:desktopTest` | 42 | 0 | |
| `:shared:data:desktopTest` | 89 | 0 | +唯一索引 +重复修复 +查询契约 |
| `:composeApp:desktopTest` | 150 | 0 | |
| `:app:testNativeDebugUnitTest` | 349 | 0 | 1 跳过（公式对照） |
| 外部解析器回归 | 73 | 0 | `tools/compare_regression.py` exit 0 |
| `scripts/run-local-gates.ps1` | 10 门禁 | 0 | 全部门禁通过 |

## A3 停止点（真实缺陷，已修复）

方案预设的「历史重复记录 ID」审计在实施中由回归测试 `repairsLegacyDuplicateRecordIdsInArchivesAndOnRestart` 实证：`learning_entry.entry_id` 加唯一索引后，`saveArray` 的 `INSERT OR REPLACE` 会**静默覆盖**重复 ID 的旧行（2 条变 1 条）。修复在 `NormalizedStudyState.saveArray` 中按序重命名重复 ID（`record_<uuid>`）保留全部行，新增测试 `saveArrayRepairsDuplicateRecordIdsInsteadOfSilentlyOverwriting` 钉死。

## 与方案文本的偏差（均已留档）

1. **`kotlin-dsl` 不可用**：离线缓存无该插件标记，约定插件改用 KGP JVM + `java-gradle-plugin`（等价能力）。
2. **E2 可见性收紧未做**：方案称外部写入仅 4 处，实测生产代码 44 处 + 测试 22 处（`QuizBackupManager` 17 处等）；为避免大面积回归，留档为后续任务。
3. **F2 全量迁移缩减**：旧 11 个测试文件含 4 种异构夹具（RecordingDriver/双驱动/落盘目录），全量迁移风险大于收益；共享夹具落地并被 3 个新测试采用，其余留档待迁。
4. **P1–P6 前置条件**（真实库样本、release 归档裁定）属仓库负责人决策，未阻塞代码阶段，已标注。
