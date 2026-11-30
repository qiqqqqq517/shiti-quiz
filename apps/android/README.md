# 拾题 Android + Windows 工程

手机端使用 Android 原生 Compose，电脑端首期使用 Windows Compose Desktop。两端的题目模型、解析/判题核心、SQLDelight schema 和主要 Compose 页面逐步共享。浏览器 Web 与 WebView 不再是 Gradle 构建目标；原 `apps/web/` 源码和 `app/src/main/assets/web/` 只保留作历史/数据兼容参考。

## 工程模块

| 模块 | 职责 |
| --- | --- |
| `app/` | Android 手机宿主；当前原有 Compose 页面与业务仍在迁移期间保留 |
| `shared/core/` | Android 与 Windows 共用的题目模型、文档导入、ZIP 读取、评分与错题复习规则 |
| `shared/data/` | SQLDelight schema、Android/JVM SQLite drivers、题库仓库、兼容数据格式 |
| `shared/ai/` | 共享 AI 客户端、端点策略、结构化任务、取消和结果校验 |
| `shared/cloud/` | 共享 WebDAV/MinerU 客户端、备份元数据和识别结果解码 |
| `composeApp/` | 手机和桌面共用的 Compose 页面与交互 |
| `desktopApp/` | Windows JVM 启动入口、桌面文件选择、EXE/MSI 与可运行发行目录 |

## 构建

从 `apps/android/` 执行，使用 JDK 17 或 21、Android SDK 34：

```powershell
./gradlew :shared:core:allTests :shared:data:allTests :shared:ai:allTests :shared:cloud:allTests :composeApp:allTests
./gradlew :app:assembleNativeDebug
./gradlew :desktopApp:compileKotlin
./gradlew :desktopApp:createDistributable :desktopApp:packageExe :desktopApp:packageMsi
```

Android APK 输出在 `app/build/outputs/apk/native/`；Windows EXE 位于 `desktopApp/build/compose/binaries/main/exe/`，MSI 位于 `desktopApp/build/compose/binaries/main/msi/`，可运行目录位于 `desktopApp/build/compose/binaries/main/app/ShitiQuiz/`。EXE/MSI 构建需要包含 `jpackage.exe` 的完整 JDK，以及 `PATH` 中可用的 WiX Toolset 3（`candle.exe`/`light.exe`）；本机验证使用 Temurin 21。桌面运行时必须包含 `java.sql`，配置已放在 `desktopApp/build.gradle.kts`。

## Compose 界面流程验收

`com.shiti.quiz.compose.DesktopUiFlowTest` 使用真实 `ShitiSharedApp`、Compose 测试控件和独立临时 SQLite 数据库，覆盖导入、练习、交卷和持久化恢复。平台文件选择通过测试适配器提供输入，不打开系统文件对话框。恢复检查会先销毁 composition、关闭数据库，再重新打开同一数据库并创建新的 composition；这验证重新启动页面后的持久化读取，不等同于操作系统杀进程测试。

在有桌面显示环境的 Windows 上，从 `apps/android/` 执行：

```powershell
.\gradlew.bat :composeApp:desktopTest --tests com.shiti.quiz.compose.DesktopUiFlowTest
```

Linux 无显示环境需要安装 `xvfb` 和 `xauth`，然后运行：

```bash
SKIKO_RENDER_API=SOFTWARE xvfb-run --auto-servernum bash ./gradlew :composeApp:desktopTest --tests com.shiti.quiz.compose.DesktopUiFlowTest
```

完整 Compose 回归可去掉 `--tests` 参数。桌面数据与服务层的独立验收仍由 `:desktopApp:test --tests com.shiti.quiz.desktop.DesktopCrossPlatformFlowTest` 覆盖。测试 HTML 报告和 JUnit XML 分别位于各模块的 `build/reports/tests/` 与 `build/test-results/`。

`.github/workflows/android-quality.yml` 在 Linux 虚拟显示环境中运行全部 Compose 测试（包含上述界面验收）和共享模块回归，在 Windows runner 上运行全部桌面 JVM 测试（包括使用 DPAPI 的凭据测试）并编译桌面入口；Android job 运行 repository 单元测试及 Debug APK 构建，API 34 x86_64 模拟器 job 运行云恢复安全 instrumentation 测试。CI 无论成功或失败都会尝试上传已有测试报告；构建成功时还会上传 Debug APK、桌面测试报告和编译 JAR，保留 14 天。该 JAR 不包含桌面分发所需的完整运行时与依赖，安装包仍按上面的 EXE/MSI 命令生成。

## 当前迁移边界

- Android 持久化路径为 `QuizRepository → AndroidQuizStorage → shared CanonicalStateStore → SQLite`。题库从规范表读取；增量更新只写变更行，未变化快照跳过题目编码。学习状态仍用 SQLite `legacy_state` 内的兼容 JSON，与共享 `StudyStore` 共用表示。
- 首次迁移以最新的旧 preferences 为输入，将内容替换和独立 `android_sqlite_primary_v2` 标记放入同一事务。旧镜像版本不作为迁移完成依据；失败回滚后可重试。成功后 preferences 仅留作归档和已有凭据迁移来源，旧镜像不能再覆盖主库，也不会在主动清空后复活旧数据。
- 62 个外观、学习及非密钥 AI 偏好通过 `AndroidSettingsStore` 在后台 writer 延迟 150 ms 合并；设置保存不遍历题目。内容写入、备份读取和 Activity 进入后台会刷新待写设置，失败保留并在界面提示重试。启动读取与迁移在后台进行，加载失败时不进入主界面。
- 考试草稿写入 SQLite；交卷事务同时保存记录、更新错题并删除草稿。开始新考试前先清除旧草稿，重置考试先清内存状态再清草稿，避免草稿写入失败时重启恢复与当前结果不一致的旧考试。覆盖恢复保留 `noBackupFilesDir/cloud_restore_safety/pending.json` 安全日志，失败或重启时回滚未完成恢复。启动读取按内容分区独立容错，单个学习状态 JSON 损坏只丢弃该分区，不阻塞进入应用。
- Windows 题库导入、练习与考试使用共享 parser/evaluator 和 SQLite repository；共享 `BackupCodec` 已实现 JSON/ZIP 内容、图片和学习状态兼容，`CloudBackupService` 已接入 WebDAV 上传、下载校验和恢复。共享 AI 已接入设置、单题分析/追问、批量题库增强、学习提示与变式题。各端后台调度、凭据及设备交互继续由平台适配器负责。
- `QuizRepository` 保留 Android 页面兼容 facade、初始化迁移和持久化协调；会话由 `StudySessionController`、题库与题目编辑由 `QuizCatalogController`、错题/收藏/斩题由 `QuizLearningController`、设置由 `QuizSettingsController`、备份与安全恢复由 `QuizBackupManager` 分别负责。编解码与内容完整性修复由 `QuizContentCodec`、`QuizContentSanitizer` 独立实现，各 owner 通过显式 host 端口访问共享状态。收敛两端备份实现、按需要规范化学习 JSON 及共享更多页面仍是后续工作。
- Web 构建 flavor 与 Android WebView launcher 已退出目标构建；旧文件暂留，不会由以上命令构建。

## AI 使用与凭据

Android 沿用“我的”页面中的 AI 配置和 Keystore。进入题库详情展开“AI 题库增强”，可选择补解析、核对或知识点/难度/标签建议；练习页展开“AI 提示与学习辅导”查看分层提示，答题后可复盘与生成变式题。

Windows 在“数据与设置”填写 OpenAI-compatible API 地址、模型、密钥和 15–180 秒超时，并可测试连接。本机 Ollama/LM Studio 支持无 Key；公网使用 HTTPS。配置保存在应用数据目录的 `ai-profile.properties`，其中密钥是当前用户 DPAPI 密文，解密通过 Windows PowerShell 系统组件完成，不将凭据放在进程参数中。换 Windows 账户或设备后重新配置。

题库 AI 结果先作为建议展示，采纳前同时校验 `(bankId, questionId)` 和完整题目快照。取消保留已完成结果，失败可重试；变式题另存新库，解析/元数据更新保留当前练习成绩。新共享能力不发送图片，图片题和完形填空会明确提示暂不支持；AI 结果的内容正确性仍需人工核对。

## 解析回归

原外部 parser regression runner 直接消费 `shared/core` 的 JVM 源集。执行：

```powershell
cd ../../test/native-parser-regression
./run-external-regression.ps1
```

Windows 上的 JVM 测试建议为仓库创建并核对 ASCII 路径映射（本机使用 `Y:\apps\android`），避免中文工作目录下 Gradle Test Executor 的 classpath 发现问题。同一轮测试、APK 构建和 Windows 打包必须始终使用同一映射路径，不能交替使用映射路径和实体路径；沿用工程锁定的 JDK 17 或 21。

本轮主存储迁移验证（2026-11-26）：Android、共享模块、Compose 与桌面共 570 项测试，569 通过、1 项公式对照专用测试跳过；桌面编译与 Debug APK 构建通过。报告归档于仓库 `.reports/sqlite-primary-2026-11-26/`。本轮尚未做设备交互或耗时实测。此前桌面 MSI 已生成并完成启动检查，安装/卸载及端到端交互仍待验收。Kotlin 1.9.24 与 AGP 8.5.2 会给出已知兼容范围警告，后续需要升级并锁定兼容版本组合。
