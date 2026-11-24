# 软件接线问题修复实施计划

**目标：** 修复接线审查 W01–W10 及两项 P3 主题问题，保留现有 Android / Windows 架构和工作区改动。

**方案：** 按报告已获用户批准的修复方向实施：稳定来源身份、明确会话切换、持久草稿、成组配置、不可变异步输入、任务取消边界及数据库一致读取。复用审查阶段已运行的 RED 证据，将缺陷用例转为正式行为回归；新行为先运行失败用例再实现。仅做本地修改、离线验证和构建，不提交、安装、发布。

**技术：** Kotlin、Compose Android / Desktop、SharedPreferences、SQLDelight、JUnit / Robolectric。

## 分工与步骤

- [x] Android（fix_android）：修复 W01 笔迹稳定 bankId / questionId 与结束前 flush；W03 详情传入目标题库；W04 导入草稿跨配置导航与重建；W05 新会话结算旧作答。文件为 app/src/native 对应 Repository / Screen / AppShell / 状态类及 testNative。
- [x] Windows 界面（fix_desktop_ui）：修复 W06 单选判断自动下一题边界；W07 输入快照与结果版本校验、禁用忙碌编辑；统一 P3 主题默认与深色主色。文件为 composeApp/study、importer、App 和 settings 及 desktopTest。
- [x] 服务（fix_services）：修复 W02 整组 WebDAV 配置/凭据与账户绑定；W08 取消信号到提交前检查、提交阶段禁用取消；W09 文本与图片清单一起保存。文件为 composeApp/platform 与 cloud 服务及 desktopTest。
- [x] 主代理：修复 W10，统一收集数据库内容快照后在事务外读资产/序列化；为 W08 在 BackupCodec 中提供提交前取消及提交边界钩子，避免多人修改同一文件。
- [x] 主代理：集中运行新增 RED 与定向 GREEN，审阅各代理交付和跨模块调用，补齐必要边界回归。
- [x] 主代理：运行 shared core/data/ai、compose、desktop、Android 全量相关测试、迁移校验、Debug 构建、Lint、外部解析器回归；记录准确数量与界面/设备验收边界。
- [x] 主代理：检查本轮基线差异，更新修复记录与原审查当前状态，交付可追溯证据。

## 验证与证据

既有审查基线：348 项全部通过；独立诊断 12 项，9 个正确行为断言失败、3 项证明自动跳题错误触发。证据保留于 `.reports/wiring-audit-2026-11-21/`。

本轮基线 287 个源码/配置文件快照与 SHA256 已保存于 `.reports/wiring-fixes-2026-11-21/baseline/` 和 baseline-files.json。

集中验证在 `apps/android` 下，用本机 JDK21 / Android SDK 执行：

```powershell
$env:JAVA_HOME = 'D:\Android\Android Studio\jbr'
$env:ANDROID_HOME = 'D:\Android\SDK'
.\gradlew.bat --offline --no-build-cache '-Pkotlin.incremental=false' '-Dorg.gradle.jvmargs=-Xmx2048m -Dfile.encoding=GBK' :shared:core:desktopTest :shared:data:verifyCommonMainQuizDatabaseMigration :shared:data:desktopTest :shared:ai:desktopTest :composeApp:desktopTest :desktopApp:test :app:testNativeDebugUnitTest :app:assembleNativeDebug :app:lintNativeDebug
```

Gradle 由主代理单独调度，不与子代理并行构建。先跑定向测试，再完整集成。失败时修正原因再继续，不通过关闭检查或放松行为断言达成通过。

最终完成：392 项正式测试、72 项解析器回归、迁移验证、Android Debug APK 与 Lint、Windows 分发目录和 MSI 均通过。详细结果及环境修正见 `docs/软件接线修复-2026-11-21.md` 与 `.reports/wiring-fixes-2026-11-21/verification-final.json`。
