# 拾题 KMP 架构重写实施计划

> **For agentic workers:** 按任务逐项执行；每个任务完成后运行列出的验证命令，再进入下一任务。所有步骤使用 checkbox 跟踪。

**Goal:** 在保留 Android 原生行为和旧备份兼容性的前提下，建立 Android + Windows Compose Multiplatform 架构，逐步迁移共享核心、数据层和界面，并完成本机构建与启动验证。

**Architecture:** 新工程采用 `:shared:core`、`:shared:data`、`:composeApp`、`:androidApp`、`:desktopApp` 五个职责模块。第一阶段先以 KMP/JVM 可编译骨架和共享解析核心为护栏；第二阶段接入 SQLDelight 与 Android 数据迁移；第三阶段按页面迁移 Compose 状态；最后由 Android/Windows 平台适配层提供文件、凭据、图片、网络和任务调度能力。旧 `apps/web` 与 WebView flavor 暂不作为目标构建。

**Tech Stack:** Kotlin Multiplatform、Compose Multiplatform、Android Gradle Plugin、Gradle、SQLDelight、JUnit/Robolectric、Windows Compose Desktop distribution、现有 parser regression runner、apkstart（若本机可用）。

---

## 约束与执行规则

- 当前工作区有大量未提交修改。严禁 `git reset --hard`、`git clean -fd`、全量复制覆盖或删除现有源码；新代码只做增量修改。
- 每次编译只使用目标任务：Android native debug/release、共享测试、Windows desktop；不运行 Web、JS、WebView 构建任务。
- 每个迁移步骤必须保留旧 facade 或兼容入口，直到新路径通过对应回归测试。
- 数据迁移以“原数据保留、事务成功才标记完成、失败可重试”为硬条件。
- 电脑端首期只支持 Windows；不创建 macOS/Linux/iOS target。

## 任务 0：保存设计与计划基线

**Files:**
- Create: `docs/superpowers/specs/2026-11-21-shiti-kmp-architecture-design.md`
- Create: `docs/superpowers/plans/2026-11-21-shiti-kmp-architecture-implementation-plan.md`

- [ ] 检查两个文档没有 `TBD`、`TODO`、未定义模块名或与“不构建网页”冲突的步骤。
- [ ] 只暂存本计划与设计文档，确认 `git diff --cached --name-only` 只包含这两个文件。
- [ ] 创建独立文档提交，提交信息为 `docs: define android windows kmp architecture`；不得将当前工作区其他修改带入提交。

验证：

```powershell
rg -n 'TBD|TODO|待定' docs/superpowers/specs/2026-11-21-shiti-kmp-architecture-design.md docs/superpowers/plans/2026-11-21-shiti-kmp-architecture-implementation-plan.md
git diff --cached --name-only
```

期望：第一条命令无输出；第二条只列出两个新文档。

## 任务 1：记录当前可复现实况

**Files:**
- Create: `.reports/kmp-migration/baseline-2026-11-21.md`
- Modify: none

- [ ] 记录当前 Git 工作区状态、Gradle/Kotlin/JDK/Android SDK 版本和 `apkstart` 探测结果。
- [ ] 运行已有 Android 原生单元测试任务；若失败，记录第一个失败及其是否由工作区既有改动导致，不修改测试来掩盖失败。
- [ ] 运行 `test/native-parser-regression/run-external-regression.ps1`；记录通过/失败数量和报告位置。
- [ ] 运行 `:app:assembleNativeDebug`，只生成 Android native 产物。

验证命令：

```powershell
Get-Command java, javac, adb, apkstart -ErrorAction SilentlyContinue
java -version
adb devices
./gradlew -p apps/android :app:testNativeDebugUnitTest --no-daemon
powershell -ExecutionPolicy Bypass -File test/native-parser-regression/run-external-regression.ps1
./gradlew -p apps/android :app:assembleNativeDebug --no-daemon
```

期望：每个命令的退出码、耗时和失败摘要写入 baseline；不调用 `assembleWeb*`。

## 任务 2：建立 KMP 构建骨架

**Files:**
- Modify: `apps/android/settings.gradle.kts`
- Modify: `apps/android/build.gradle.kts`
- Modify: `apps/android/gradle.properties`
- Create: `shared/core/build.gradle.kts`
- Create: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/CoreMarker.kt`
- Create: `shared/core/src/commonTest/kotlin/com/shiti/quiz/core/CoreMarkerTest.kt`
- Create: `shared/data/build.gradle.kts`
- Create: `composeApp/build.gradle.kts`
- Create: `desktopApp/build.gradle.kts`
- Create: `desktopApp/src/jvmMain/kotlin/com/shiti/quiz/desktop/Main.kt`

- [ ] 在根 Gradle settings 中增加 `:shared:core`、`:shared:data`、`:composeApp`、`:desktopApp`，保留 `:app` 以便旧 Android native 继续编译。
- [ ] 为 `shared:core` 声明 Android target 与 JVM desktop target；common source set 只使用跨端 API。
- [ ] 为 `desktopApp` 声明 Compose Desktop `jvm` target，Windows 分发只配置 `Msi` 和当前开发所需可运行目录。
- [ ] 加入最小 `CoreMarker` 和一个 `commonTest`，验证 KMP 编译链而不是空模块假成功。
- [ ] 不在新 settings 或任务中引入 Web/JS target，不修改 `apps/web`。

验证命令：

```powershell
./gradlew -p apps/android :shared:core:allTests :desktopApp:compileKotlinJvm --no-daemon
./gradlew -p apps/android :desktopApp:packageMsi --no-daemon
```

期望：共享测试通过，Windows MSI 任务可执行；如果插件版本不兼容，先固定一组可工作的版本并在 baseline 中记录。

## 任务 3：迁移共享题目模型与导入核心

**Files:**
- Create/Move: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/model/Question.kt`
- Create/Move: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/model/ImportModels.kt`
- Create/Move: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/importer/`
- Create/Move: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/validation/ImportValidator.kt`
- Create/Move: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/score/ImportStrategyScorer.kt`
- Modify: `test/native-parser-regression/runner/src/main/kotlin/RegressionRunner.kt`
- Modify: `test/native-parser-regression/runner/build.gradle`
- Create: `shared/core/src/commonTest/kotlin/com/shiti/quiz/core/importer/ParserCompatibilityTest.kt`

- [ ] 先复制而不是删除现有 `apps/android/app/src/native/.../importer` 文件，将模型、解析、评分和验证移入 shared core；保留旧包名 facade 以避免现有 UI 立即断裂。
- [ ] 对依赖 `Context`、`Bitmap`、Android 文件 API 或 `SafeZipReader` 的代码建立接口；图片抽取留在 Android 适配层，纯文本/CSV/答案区解析进入共享核心。
- [ ] 保持 `parseStandardText`、`parseDualText` 的输入输出语义、题号和警告内容不变。
- [ ] 让外部 regression runner 依赖 shared core，而不是直接编译旧源文件；expected JSON 不改。
- [ ] 为解析结果、评分和校验增加至少一个 commonTest，覆盖标准题、双文件、集中答案区和多空填空。

验证命令：

```powershell
./gradlew -p apps/android :shared:core:allTests --no-daemon
powershell -ExecutionPolicy Bypass -File test/native-parser-regression/run-external-regression.ps1
```

期望：现有回归样例全部保持原结果；失败时回退 facade 适配，不修改 expected 规避差异。

## 任务 4：抽取共享判题与学习用例

**Files:**
- Create: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/study/AnswerEvaluation.kt`
- Create: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/study/PracticeSession.kt`
- Create: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/study/ExamSession.kt`
- Create: `shared/core/src/commonMain/kotlin/com/shiti/quiz/core/study/WrongBookPolicy.kt`
- Create: `shared/core/src/commonTest/kotlin/com/shiti/quiz/core/study/StudyRulesTest.kt`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt`

- [ ] 从 `QuizRepository` 复制当前答案比较、分值计算、抽题、选项稳定打乱、错题状态推进和考试汇总逻辑到纯 Kotlin service。
- [ ] 让新 service 使用显式输入/输出数据类，不读 Compose state、`Context` 或 SharedPreferences。
- [ ] 在旧 `QuizRepository` 中先调用新 service，再保留原属性和方法签名给现有页面使用。
- [ ] 增加测试覆盖单选、多选、判断、填空、多空、简答、考试超时和错题连续答对规则。

验证命令：

```powershell
./gradlew -p apps/android :shared:core:allTests :app:testNativeDebugUnitTest --no-daemon
```

期望：原有考试/备份兼容测试通过，新规则测试通过；UI 不需要在这一任务中迁移。

## 任务 5：建立 SQLDelight 数据契约与备份 codec

**Files:**
- Modify: `shared/data/build.gradle.kts`
- Create: `shared/data/src/commonMain/sqldelight/com/shiti/quiz/data/Database.sq`
- Create: `shared/data/src/commonMain/kotlin/com/shiti/quiz/data/DatabaseFactory.kt`
- Create: `shared/data/src/commonMain/kotlin/com/shiti/quiz/data/BackupCodec.kt`
- Create: `shared/data/src/commonMain/kotlin/com/shiti/quiz/data/SchemaMigrations.kt`
- Create: `shared/data/src/androidMain/kotlin/com/shiti/quiz/data/DriverFactory.android.kt`
- Create: `shared/data/src/jvmMain/kotlin/com/shiti/quiz/data/DriverFactory.jvm.kt`
- Create: `shared/data/src/commonTest/kotlin/com/shiti/quiz/data/BackupCodecTest.kt`

- [ ] 定义题库、题目、选项、错题、收藏、斩题、记录和设置的最小 schema；使用稳定 ID 和 schema version，不把 API Key 字段写入 schema。
- [ ] 为 Android 提供 Android SQLite driver，为 Windows JVM 提供 SQLite driver；两者使用同一 schema 和事务 API。
- [ ] 实现版本化 JSON/ZIP backup codec，保留现有 Web/Android 备份字段的兼容读取；写出新版本时只写规范字段。
- [ ] 恢复操作先解析与校验，再在一个事务内写入；异常时验证数据库内容不变。
- [ ] 增加凭据字段扫描测试，确保备份结果不包含 AI Key、MinerU Token 和 WebDAV 密码。

验证命令：

```powershell
./gradlew -p apps/android :shared:data:allTests :shared:data:compileKotlinJvm --no-daemon
```

## 任务 6：实现 Android SharedPreferences → SQLDelight 迁移

**Files:**
- Create: `shared/data/src/commonMain/kotlin/com/shiti/quiz/data/LegacyMigrationResult.kt`
- Create: `shared/data/src/androidMain/kotlin/com/shiti/quiz/data/LegacyAndroidPreferencesReader.kt`
- Create: `shared/data/src/androidMain/kotlin/com/shiti/quiz/data/AndroidDatabaseBootstrap.kt`
- Create: `shared/data/src/androidTest/kotlin/com/shiti/quiz/data/LegacyPreferencesMigrationTest.kt`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/MainActivity.kt`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt`

- [ ] 在应用初始化阶段检测迁移标记；未迁移时只读旧 SharedPreferences 并生成候选内容。
- [ ] 复制图片到临时目录，完成 JSON/题库完整性校验后，在 SQLDelight 事务中写入数据并提交迁移标记。
- [ ] 迁移失败时删除本次临时文件，保留旧 preferences 和数据库原内容，返回可读诊断。
- [ ] 迁移成功后保留旧 preferences 至少一个版本周期，不自动删除；重复启动只读数据库并验证幂等。
- [ ] 让 `QuizRepository.init` 先调用 bootstrap，再以 facade 方式访问新数据层。

验证命令：

```powershell
./gradlew -p apps/android :app:testNativeDebugUnitTest --no-daemon
./gradlew -p apps/android :app:connectedNativeDebugAndroidTest --no-daemon
```

期望：迁移、重复启动和失败注入测试通过；没有用户数据删除或明文凭据写盘。

## 任务 7：创建共享 Compose 应用壳与 Windows 宿主

**Files:**
- Modify: `composeApp/build.gradle.kts`
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/App.kt`
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/AppState.kt`
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/navigation/AppRoute.kt`
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/theme/Theme.kt`
- Create: `desktopApp/src/jvmMain/kotlin/com/shiti/quiz/desktop/Main.kt`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/MainActivity.kt`

- [ ] 把 `ShitiAppShell` 的路由状态模型复制成平台无关 `AppState`，先只接入首页、导入、练习、考试和我的页面占位路由。
- [ ] Windows `Main.kt` 创建 Compose `Window`，设置默认窗口尺寸、最小尺寸、关闭回调和应用图标。
- [ ] Android `MainActivity` 继续由 Android 生命周期承载，并在不改变旧入口的情况下调用共享 `App`。
- [ ] 共享页面禁止直接引用 `Context`、`Activity`、`java.awt.FileDialog`；文件选择通过平台接口注入。
- [ ] 为 Windows 配置 `packageMsi`、开发运行任务和输出目录，确保不依赖 WebView。

验证命令：

```powershell
./gradlew -p apps/android :desktopApp:compileKotlinJvm :desktopApp:packageMsi :app:assembleNativeDebug --no-daemon
```

## 任务 8：按业务批次迁移 Compose 页面

**Files:**
- Create/Modify: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/screens/`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/ui/app/ShitiAppShell.kt`
- Modify: `apps/android/app/src/native/java/com/shiti/quiz/ui/screens/*.kt`
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/platform/PlatformServices.kt`

- [ ] 第一批迁移首页、题库列表、题库详情、我的和设置，验证数据库读取与路由返回栈。
- [ ] 第二批迁移导入、预览、图片题和文档识别入口；Android 图片抽取与 Windows 文件选择通过平台端口调用。
- [ ] 第三批迁移练习、考试、错题本、收藏和学习记录；共享 use case 产生状态，页面不直接改数据库。
- [ ] 第四批迁移 AI、WebDAV、数据管理和文档任务卡；平台请求/凭据/后台任务通过适配器接入。
- [ ] 每迁移一个批次保留旧屏幕或兼容路由，只有新屏幕通过对应 smoke test 后才切换默认入口。
- [ ] Windows 侧栏、键盘快捷操作、窗口尺寸和文件拖入由桌面适配层补齐；Android 保持底栏/平板侧栏行为。

验证命令：

```powershell
./gradlew -p apps/android :app:testNativeDebugUnitTest :desktopApp:compileKotlinJvm --no-daemon
```

## 任务 9：收口平台能力与发布配置

**Files:**
- Create: `composeApp/src/commonMain/kotlin/com/shiti/quiz/compose/platform/PlatformServices.kt`
- Create: `apps/android/app/src/native/java/com/shiti/quiz/platform/AndroidPlatformServices.kt`
- Create: `desktopApp/src/jvmMain/kotlin/com/shiti/quiz/desktop/WindowsPlatformServices.kt`
- Modify: `apps/android/app/build.gradle.kts`
- Modify: `desktopApp/build.gradle.kts`
- Modify: `.gitignore`
- Modify: `apps/android/README.md`

- [ ] Android 实现文件选择、图片解码、Keystore 凭据、WorkManager 自动备份和 crash log。
- [ ] Windows 实现文件选择、应用数据目录、Windows 凭据保护、HTTP 客户端、计划任务和 crash log；禁止把密钥写入普通配置文件。
- [ ] Android 构建只暴露 `nativeDebug/nativeRelease` 作为目标；不运行、不发布 `web` flavor。
- [ ] Windows 只配置 MSI 与可运行目录，不配置 macOS/Linux 发行格式。
- [ ] 更新 README/构建说明，明确手机 APK、Windows 桌面包和不构建网页的边界。

## 任务 10：最终自动化验证与本机验收

**Files:**
- Create: `.reports/kmp-migration/final-2026-11-21.md`
- Modify: none unless a test exposes a concrete defect

- [ ] 运行 shared core/data 测试、Android native 单元/仪器测试、解析回归和备份兼容测试。
- [ ] 运行 Android native debug/release 构建；若 `apkstart` 可执行且检测到设备，安装 APK、启动应用、检查首屏和日志；设备不可用时记录原因。
- [ ] 运行 Windows `run`/`packageMsi`，启动程序，检查首启数据库、文件导入、练习、备份恢复和关闭；记录窗口和日志结果。
- [ ] 用 `rg` 检查最终 Gradle 构建脚本没有把 Web/JS/WebView 作为交付任务；不删除旧 Web 文件。
- [ ] 生成报告，列出每条命令的退出码、产物路径、测试数量、未完成项目和可复验步骤。

验证命令：

```powershell
./gradlew -p apps/android :shared:core:allTests :shared:data:allTests :app:testNativeDebugUnitTest :app:assembleNativeDebug :app:assembleNativeRelease :desktopApp:packageMsi --no-daemon
powershell -ExecutionPolicy Bypass -File test/native-parser-regression/run-external-regression.ps1
Get-ChildItem apps/android/app/build/outputs/shiti-quiz, desktopApp/build/compose/binaries -Recurse -ErrorAction SilentlyContinue
```

期望：共享测试、解析回归、Android native 构建和 Windows MSI 全部通过；若环境或外部服务阻断，报告必须明确指出阻断点，不能把未运行当作通过。

