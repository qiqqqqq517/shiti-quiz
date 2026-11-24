# 拾题电脑端数据读取优化实施计划

**目标：** 保留 Kotlin/Compose 共享能力，消除首页及题库总览为计数而全量解码题目的路径，减少搜索和收藏状态重算。

**架构：** 在现有 SQLDelight/StudyStore 增加只读投影；页面聚合成单次读取快照，按数据库、revision、范围隔离异步结果；不增加存储迁移或长期缓存。

**技术栈：** Kotlin 1.9.24、Compose 1.6.11、SQLDelight 2.0.2、SQLite、Kotlin coroutines、JUnit。

## 1. 共享数据读取投影

- [x] 新增 `CatalogReadProjectionTest` 和 `StudyReadProjectionTest`；先运行并记录缺失 API 的 RED。
- [x] `QuizDatabase.sq` 增加 LEFT JOIN/COUNT 与按 bank/id 集合查询；`QuestionBankStore` 增加 `questionCounts()`、`questionsById()`，ID 去重并按 500 条分批。
- [x] `StudyStore` 增加 `favoriteKeys()`、`favoriteCount()`、`recordSummaries()`；`StudyModels` 增加记录摘要类型，默认值跟随现有 codec。
- [x] 执行 `:shared:data:desktopTest` 验证真实 SQLite 下的读取、修改刷新、身份隔离和历史格式兼容。

## 2. 首页快照

- [x] `home/HomeSnapshotTest` 用 SQL 记录验证原首页全量读取路径，再改用只读投影。
- [x] `home/HomeSnapshot.kt` 聚合计数、摘要和候选当前题目；`App.kt` 的 `HomeWorkspace` 在后台载入，保留统计、入口与复习行为。
- [x] 验证关闭智能复习不查题目、开启时只读候选题目、忽略已删除题目，并在重新读取时反映新题量和题目内容。

## 3. 题库范围读取与搜索

- [x] `catalog/CatalogSnapshotTest` 覆盖总览零题目查询、选库/分组范围、AI 展开、新增所需数据、复合收藏键和搜索字段。
- [x] `catalog/CatalogSnapshot.kt` 单事务聚合轻量元信息与当前范围题目；普通列表按计数显示，AI 展开按需加载。
- [x] `CatalogWorkspace.kt` 接入后台快照、按搜索条件变化触发后台筛选，以请求键隔离旧状态；收藏状态使用快照索引。
- [x] 搜索字段和筛选组合保持一致，不因展开详情和弹窗重复过滤。
- [x] `state/WorkspaceLoad.kt` 同范围刷新保留结果，`WorkspaceLoadTest` 在真实 Compose runtime 下验证子组件记忆、迟到响应和失败重试。

## 4. 回归与测量

- [x] 运行 `:shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest :composeApp:desktopTest :desktopApp:test`，219/219 通过。
- [x] 运行 `:app:testNativeDebugUnitTest :app:assembleNativeDebug :desktopApp:packageMsi`，Android JVM 204/204 通过，APK/MSI 生成；Android 打包使用真实目录，JVM 测试使用 ASCII 联接目录，避免 D8 路径混用。
- [x] 运行 `:desktopApp:createDistributable`，隔离数据目录启动并确认实际应用子进程创建“拾题”窗口和 SQLite 数据库。
- [x] 使用合成大题库比较相同读取任务优化前后耗时与完整题目查询数量，报告样本规模、测量方式和局限。
- [x] 将日志和本次变更前副本保存到 `.reports/desktop-performance-2026-11-22/`；更新完成记录，不自动提交。
