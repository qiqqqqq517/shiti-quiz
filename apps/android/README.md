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

## 当前迁移边界

- 原 Android `QuizRepository` 仍是 Android UI 的行为与持久化 facade，Android SharedPreferences → SQLDelight 镜像已保留旧 preferences 为当前数据源；镜像快照带单调 generation，拒绝旧版本覆盖，并在旧题库 JSON/条数/ID 不匹配时跳过镜像。
- Windows 桌面 Compose 页面已接入题库列表、文件/文本导入预览、基础练习/考试和本地数据库。共享 AI 已接入设置、单题分析/追问、批量题库增强、学习提示与变式题；旧错题、收藏、记录、文档识别、WebDAV 与完整备份流程仍在迁移。
- Windows 题库导入/练习使用 shared parser/evaluator 和 SQLite repository；备份 codec、全量学习数据双向迁移、密钥保护与自动备份仍需分阶段实现。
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

所有 Windows Gradle 命令建议从仓库的 ASCII 目录联接 `C:\shiti\apps\android` 执行，避免当前中文工作目录下 Gradle Test Executor 的 classpath 发现问题。桌面 MSI 在本机已生成并启动验证；安装/卸载及端到端交互尚未验收。Kotlin 1.9.24 与 AGP 8.5.2 会给出已知兼容范围警告，后续需要升级并锁定兼容版本组合。
