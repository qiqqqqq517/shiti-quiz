# 拾题 文档索引

这里整理当前仍建议阅读的文档入口。主要文档按主题放在独立文件夹中；历史计划和旧方案统一放在 `archive/`，避免和当前主线混在一起。

当前维护 Android 原生 Compose 与 Windows Compose Desktop，Web 版仅保留历史资料。当前已发布 `v0.9.23-native`（Android `0.9.23` / `versionCode 230`；发布 main/tag `1578e38`，受测产品 `3988601`），外部回归维护 73 个有效 parser 用例（编号 1–74，缺 35 号，为历史空号）。产品 `3988601` 发布时 Hosted CI 有两项已知失败；后续修复分支已有本地 Native 460 项（459 通过、1 条件跳过）、RaTeX 对照 1/1、Compose Desktop 201/201 的复验，Hosted CI run `46286769233` 的 attempt 2 已完成且 7/7 jobs 通过。功能完成不等于正式验收，`fullAcceptancePassed=false`；边界见[原生开发进度](./native/原生开发进度.md#工程与测试)与[CI 修复回归记录](./testing/ci-acceptance-repair-20261130.tdd.md)。功能与版本说明见根目录 [README](../README.md) 和 [CHANGELOG](../CHANGELOG.md)。

## 目录

- [用户文档](README.md#docs-user)
- [原生 Android](README.md#docs-native)
- [工程与发布](README.md#docs-engineering)
- [计划归档参考](README.md#docs-plan)
- [归档文档](README.md#docs-archive)

<a name="docs-user"></a>

## 用户文档

- 标准题库格式示例：推荐题库格式模板，含文本、Excel、普通 JSON 示例。  
  [Markdown](./标准题库格式示例/标准题库格式示例.md) / [Word](./标准题库格式示例/标准题库格式示例.docx) / [PDF](./标准题库格式示例/标准题库格式示例.pdf) / [Excel 通用模板](./标准题库格式示例/拾题_Excel题库导入通用模板.xlsx)
- 题库导入格式支持说明：支持哪些文件格式、每种格式怎么写。  
  [Markdown](./题库导入格式支持说明/拾题_题库导入格式支持说明.md) / [Word](./题库导入格式支持说明/拾题_题库导入格式支持说明.docx)
- 题库导入策略与使用指南：面向普通用户的导入入口、AI 辅助、预览检查和备份恢复说明。<br>
  [Markdown](./题库导入策略与使用指南/拾题 题库导入策略与使用指南.md) / [Word](./题库导入策略与使用指南/拾题 题库导入策略与使用指南.docx)
- 题目导入解析方法说明：解释软件如何识别题号、选项、答案、解析、集中答案区和异常提示。<br>
  [Markdown](./题目导入解析方法说明/拾题 题目导入解析方法说明.md) / [Word](./题目导入解析方法说明/拾题 题目导入解析方法说明.docx)
- WebDAV 云备份使用指南：把题库备份到自己的 WebDAV 云盘，含双端配置、云端恢复与自动备份说明。<br>
  [Markdown](./WebDAV云备份使用指南/拾题 WebDAV 云备份使用指南.md)

<a name="docs-native"></a>

## 原生 Android

- [原生开发进度](./native/原生开发进度.md)
- [解析器回归测试说明](./native/解析器回归测试说明.md)
- [测试体系整理说明](./native/测试体系整理说明.md)
- [解析器回归测试剩余关注项](./native/解析器回归测试未覆盖功能点.md)
- [安卓组件与状态说明](./native/安卓组件与状态说明.md)
- [原生 Compose 视觉规范](./native/拾题_原生Android_Compose视觉规范_v30.md)
- [安卓设计 Token 规范](./native/安卓设计Token规范.md)

<a name="docs-engineering"></a>

## 工程与发布

- [软件问题与未完成功能诊断报告（含逐项续修状态）](./软件问题与未完成功能诊断报告-2026-11-26.md)：2026-11-26 诊断基线与 2026-11-27 修复、验证及剩余限制。
- [维护手册](./universal/维护手册.md)：改功能去哪个文件、改数据库、新增模块与提交前门禁。
- [架构说明](./universal/架构说明.md)（2026-11-29 更新）：模块职责、依赖方向与两端数据流。
- [UI 性能与交互优化历史验收](./testing/ui-performance-closeout-20261129.tdd.md)：仅记录产品 `3988601` 的既有 16/16 Fresh、913 项中 912 通过与 1 条件跳过，不作为后续修复分支的验收结果。
- [Hosted CI 后续修复回归](./testing/ci-acceptance-repair-20261130.tdd.md)：记录本地 RED/GREEN、全量 Native/RaTeX/Compose 结果、Hosted CI attempt 2 的 7/7 通过回执和正式验收边界。
- [共享 UI 七批收敛路线](./superpowers/plans/2026-11-29-shared-ui-convergence.md)：关于 → 标准格式 → 记录详情 → 外观偏好 → 公式 adapter → 墨迹 adapter → 核心练习内容；后续计划，尚未在该历史验收中实施。
- [拾题底层架构重构方案](./拾题底层架构重构方案.md) 与 [拾题交互重构指南](./拾题交互重构指南.md)：本轮重构的设计依据。
- [AI 功能实现与扩展研究](./universal/AI功能实现与扩展研究.md)：双端实现、已确认问题、扩展路线与验证边界（2026-11-21）。
- [WebDAV 同步实现方案](./WebDAV同步实现方案/拾题%20WebDAV%20同步实现方案.md)
- [Git Release 操作速查](./universal/Git-Release-操作速查.md)

<a name="docs-plan"></a>

## 计划归档参考

这里收录仍有参考价值的阶段计划，但不代表当前必须按这些旧计划执行。

- [最终交互与架构重构实施方案（本地修复已验，真实环境验收未齐）](./superpowers/plans/2026-11-27-shiti-refactor-final-plan.md)：阶段 0、A–F 的任务、验证矩阵与功能保全规则；[剩余验收与设备报告修复（2026-11-29）](./testing/remaining-refactor-acceptance-20261129.tdd.md)，[最新独立再验收缺陷修复证据](./testing/reacceptance-fixes-20261128.tdd.md)，[分组练习跨题库替换补充验证](./testing/group-practice-bank-replacement-20261128.tdd.md)，[题库变更与练习快照审计](./testing/practice-catalog-snapshot-audit-20261128.tdd.md)，[此前整合与收口证据](./testing/acceptance-closeout-20261128.tdd.md)，[此前本地矩阵](./testing/final-plan-completion-20261128.tdd.md)。
- [后续功能开发计划 33-34](./archive/native/拾题_后续功能开发计划33-34.md)

<a name="docs-archive"></a>

## 归档文档

- [历史原生计划](./archive/native/)
- [历史 Web 计划](./archive/web/)
- [历史通用架构建议](./archive/universal/)
- [阶段 32-33 计划归档](./archive/native/拾题_后续功能开发计划32-33.md)
