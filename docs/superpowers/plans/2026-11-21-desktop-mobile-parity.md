# 电脑与手机功能对齐实施计划

> **For agentic workers:** 按任务分工增量实施，使用 checkbox 跟踪；共享接口变化先通知其他执行者。用户已要求执行功能对齐，本计划沿用已确认的 Android + Windows KMP 架构。

**Goal:** 以当前 Android 原生功能为基准补齐 Windows 学习、管理、导入和备份流程，保持已有手机行为与数据。

**Architecture:** 继续使用 shared:core 判题与解析、shared:data SQLite 数据、composeApp 共享页面以及 desktopApp 平台宿主。新增学习数据存储沿用 Android canonical JSON 字段；平台文件、图片和凭据经注入接口提供。Android 继续使用现有原生入口和 SharedPreferences，不切换其权威数据源。

**Tech Stack:** Kotlin 1.9.24、Compose Multiplatform 1.6.11、SQLDelight 2.0.2、OkHttp、JUnit、Windows DPAPI。

---

## 验收边界

- Windows 具备首页、题库分组与编辑、搜索、练习、考试、错题、收藏、斩题、学习记录、偏好、导入与本地备份。
- 练习支持题型/数量/范围/顺序、即时与批量、背题、上一题和跳题；结果与进度可重启恢复。
- 考试答题过程不显示答案，支持改答、按题型组卷与分值、单调时钟倒计时、手动/超时交卷、事务结算。
- 错题连续答对两次掌握，答错清除连续正确；简答和无参考答案题不进入自动判分考试。
- JSON/ZIP 遵守手机现有 schemaVersion=3 / crossPlatformSchemaVersion=1；图片和笔迹可交换，凭据不写入备份。
- Windows 平台提供文件选择、图片、DPAPI、WebDAV 和 MinerU 接入；系统后台调度与应用运行时调度分别验证和报告。
- 手机专属 launcher 图标、Activity/触控笔生命周期保留平台行为。

## 任务 1：共享学习与备份数据

**Files:** `apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/StudyStore.kt`、`StudyModels.kt`、`BackupCodec.kt`、现有 `QuestionBankStore.kt`，及 `src/desktopTest` 对应行为测试。

- [x] 先增加持久化、同题跨库隔离、错题掌握、考试重复交卷、关联删除、备份往返与恢复失败回滚测试，验证缺失行为失败。
- [x] 实现基于 legacy_state 的 canonical 学习集合、记录、设置、顺序进度与事务结算。
- [x] 补题库重命名/编辑/删除与关联引用同步。
- [x] 实现备份预览、JSON/ZIP 导出、合并副本/替换恢复与图片路径归一化。
- [x] 执行 `:shared:data:desktopTest`，保留 red/green 日志。

## 任务 2：学习会话与页面

**Files:** `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/` 及 `src/desktopTest` 对应测试。

- [x] 先覆盖考试答案隐藏、改答、超时、幂等结算、题型选题、批量练习与顺序进度。
- [x] 实现独立于 Composable 的学习会话；按 bankId+questionId 定位题目。
- [x] 实现按题型答题、练习设置/提交/完成、考试设置/倒计时/答题卡/交卷。
- [x] 复用现有 AI 面板；题目编辑与笔迹保存不得重置会话。

## 任务 3：平台与导入服务

**Files:** `apps/android/desktopApp/src/main/kotlin/com/shiti/quiz/desktop/`、`composeApp/.../platform/`、`composeApp/.../importer/` 与独立云服务文件。

- [x] 增加可测试的平台接口，提供带文件名/文本/图片的导入文件与备份读写。
- [x] 接入标准/双文件/JSON 导入与 Word/Excel 图片绑定；使用已有共享解析器。
- [x] 接入桌面 DPAPI 凭据、WebDAV 备份与 MinerU 文档任务；真实服务验收与本地模拟验证分开记录。
- [x] 实现图片显示与保存后的资源目录管理。

## 任务 4：应用导航与管理页面

**Files:** `apps/android/composeApp/.../App.kt`、`catalog/`、`collections/`、`records/`、`settings/`。

- [x] 首页汇总、题库分组/重命名/逐题编辑/删除确认、跨库搜索。
- [x] 错题筛选与复习、收藏练习、斩题恢复、学习记录列表与逐题详情。
- [x] 外观/字号/学习偏好、数据导出/恢复预览与确认。
- [x] 实现桌面窄窗口与滚动、导航返回与未完成学习会话退出确认；窄窗口人工走查待完成。

## 任务 5：整体验证与交付

- [x] `:shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :composeApp:desktopTest :desktopApp:test`。
- [x] `:app:testNativeDebugUnitTest :app:assembleNativeDebug :desktopApp:packageMsi`。
- [x] 外部解析回归 72 项，跨端备份/图片/笔迹与独立 SQLite 重开后台流程，Windows 分发程序实际启动。
- [ ] Windows 完整关键界面流程、窄窗口及 MSI 安装/卸载；按用户要求不再操作界面。
- [ ] 手机真机、真实外部服务，以及 Windows 退出后的系统后台自动备份调度验收。
- [x] 记录生成物、测试统计和仍需设备/外部服务验证的项目；未验证项不标记通过。

所有构建使用本机 JDK 21；不清理、回滚、提交或覆盖已有工作区修改，不调用旧 Web 构建。

结果详见 `docs/电脑与手机功能对齐-2026-11-21.md`；本轮 348 项自动化测试及 72 项解析回归通过，GUI、真机与真实服务验证单列。
