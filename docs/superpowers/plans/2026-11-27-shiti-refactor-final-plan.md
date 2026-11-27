# 拾题架构与交互重构实施方案

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

| | |
| --- | --- |
| **版本** | 定稿 · 2026-11-27 |
| **基线** | `main@2728e78`，含当前工作树中尚未提交的续修 |
| **设计依据** | [底层架构重构方案](../../拾题底层架构重构方案.md) · [交互重构指南](../../拾题交互重构指南.md) |
| **目标** | Android 与 Windows 的业务写入收敛到共享应用层；落地「刷题｜题库｜复习｜我的」四组导航与不限题数的「直接开始」随机练习 |
| **范围** | 7 个阶段（0、A–F），30 个任务。阶段 0–E 改代码，阶段 F 只改测试与文档 |
| **技术栈** | Kotlin 1.9.24 · KMP（`jvmAndAndroidMain` 中间源集）· Compose · SQLDelight 2.0.2 · AGP 8.5.2 · JUnit 4 + kotlin-test |

**执行方式。** 严格按阶段顺序推进，每个任务一次提交，可单独 `git revert`。任务内的步骤按编号执行，"先写失败测试"的步骤不得跳过。每个任务提交前跑该任务末尾列出的验证命令，并对照下文"功能保全规则"逐条核对。文中行号为编写时位置，动手前用 `rg` 重新定位。

**两种检查点。** 文中的检查点分两类，执行时不要混：

- **判定式**（写作"若…则…"）：结果取决于当时环境，两条路都是预定方案，按判定条件选一条，不需要再决策。
- **停止式**（写作"**停止**"）：条件不满足时不得继续，必须先解决根本问题。全方案共 3 处：A3 历史库有重复记录 ID、F1 两种夹具方案都不可行、C3 旧快照覆盖测试不通过。


## 功能保全规则（全阶段适用）

**重构不删除、不隐藏、不禁用任何现有功能。** 每个任务都必须同时满足下面四条，否则不得提交。

| 规则 | 怎么证明 |
| --- | --- |
| **R1 功能入口不丢** | 旧入口被移走前，新入口必须已经接通。提交说明里写"X 从 A 移到 B，入口 N 个→N 个"。底栏/侧栏项数变化时，逐项列出每个旧项的新去处。 |
| **R2 不留死代码** | 搬迁后旧位置用 `rg` 证明确有零引用再删；有引用就改引用，不要留 `@Deprecated` 等下一个版本。 typealias 属于过渡手段，同一提交内完成迁移并删除别名。 |
| **R3 存量数据与状态可读** | 枚举名、持久化键、JSON 字段、SQLite 列名被用户库或 `rememberSaveable` 引用时，改名必须带解码兼容分支，并用旧格式的字面量写测试。 |
| **R4 测试不减** | 现有测试只允许"迁移到新位置"或"断言更新为等价的新文案"。`git diff --stat` 里测试文件只能增不能减；一个测试被删，必须在同一提交里补上覆盖同一行为的测试并说明对应关系。 |

**违反即回退。** 每个任务末尾的提交步骤之前，跑一遍：

```powershell
# R2：列出本次提交删掉的公开声明，逐个确认仓库里已无引用
$removed = git diff --unified=0 origin/main...HEAD -- 'apps/android/**/*.kt' |
    Select-String -Pattern '^-\s*(public |internal )?(class|object|fun|val|var) (\w+)' |
    ForEach-Object { $_.Matches[0].Groups[3].Value } | Sort-Object -Unique
foreach ($name in $removed) {
    $hits = rg -n "\b$name\b" apps/android test --glob '*.kt'
    if ($hits) { "仍有引用：$name"; $hits }
}
# R4：测试文件净变化
git diff --stat origin/main -- '**/*Test*.kt' '**/test/**' '**/*Test*/**'
```

R2 输出里出现的每个符号都应能说明为什么还被引用（例如被 `test/native-parser-regression/runner` 的 `srcDirs` 引用），说不出的就是没迁干净。R4 的删除行数必须由新增测试覆盖。

---

## 开工前置条件

执行任务 0.1 之前，下列六项必须全部完成。任一项未完成，不得开始任何代码改动。

| # | 前置条件 | 完成判据 |
| --- | --- | --- |
| P1 | **工作树清零。** 当前工作树有 147 项未提交改动（111 项已跟踪文件修改、36 项未跟踪），内容是 11 月 26–27 日的诊断续修。这些改动必须先于本方案落地：由项目负责人审阅后提交到 `main`（提交说明写明"诊断续修"），或按主题拆成若干提交。**不得 `stash`**——本方案跨越多周，长期 stash 会与其他工作冲突。 | `git status --porcelain` 输出为空，或只剩本方案文档 |
| P2 | **续修改动验证通过。** P1 提交前，在干净检出上跑一遍续修自己的验证命令（见 `docs/软件问题与未完成功能诊断报告-2026-11-26.md` 第六节），确认提交的是一个已知良好的基线。 | 全部通过，结果写进 P1 的提交说明 |
| P3 | **本方案三份文档入库。** `拾题底层架构重构方案.md`、`拾题交互重构指南.md` 与本文件一起提交，让后续每条提交都能引用到同一版本的设计。 | 三个文件在 `main` 上可查 |
| P4 | **基线记录。** 在 `main` 上跑一次全量验证并保存输出到 `.reports/drafts/refactor-baseline/`（该目录已被 `.gitignore` 忽略）：测试通过数、Debug APK 的 SHA-256、外部解析器回归结果。后续每个阶段都要和这份基线对比。 | 目录下有 `tests.txt`、`apk-sha256.txt`、`regression.txt` 三个文件 |
| P5 | **真实库样本。** A3 审计和 D 阶段回归都需要一份**用户真实数据库**。`.reports/drafts/` 下现有的 `quiz.sqlite` 都是测试生成的临时库（80–114 KB），不能用于审计。从一台装有 0.9.22 的设备上取 `%LOCALAPPDATA%\ShitiQuiz\quiz.sqlite`（Windows）或 `databases/shiti-quiz.db`（Android，`adb pull`），**脱敏后**放到 `.reports/drafts/refactor-baseline/user-db/`。脱敏只需删除 `legacy_state` 中含 `api_key`、`password`、`token` 的键。 | 文件存在，且 `sqlite3 user-db/quiz.sqlite "SELECT COUNT(*) FROM question"` 能返回非零数字 |
| P6 | **`release/` APK 归档决定。** `release/` 下有 8 个历史发行 APK 被 git 跟踪（约 38 MB），而 `.gitignore` 写着 `/release/*.apk`，规则因晚于文件入库而未生效。这是有意的发布归档还是疏忽需要负责人定：若只保留在 GitHub Release，用 `git rm --cached` 移出跟踪（本地文件保留）；若继续归档，删掉 `.gitignore` 那行并在 `release/` 下加 `README.md` 说明。两种选择都单独一个提交。 | `.gitignore` 与 `git ls-files release/` 的结果一致 |

P1–P6 完成后，记录 `main` 的新提交哈希并替换本文件头部"基线"一栏的 `2728e78`。

---

## 开工前必须知道的七件事

这些是调研中确认的、会直接影响实施顺序的事实。

| 事实 | 对计划的影响 |
| --- | --- |
| Android 随机练习**逐题提交时已经落盘**：`submitPracticeQuestion` 末尾调用 `upsertPracticeSessionRecord()` + `persist()`（`StudySessionController.kt:677-679`）。 | "随时结束保存已答记录"不需要新事务。现有 `endPracticeSessionSavingSequentialProgress()` 已能做到，只需接到新按钮上。 |
| Android `nextQuestion()` 用 `coerceAtMost(maxIndex)` 截断（`StudySessionController.kt:472-479`），`count = questionCount.coerceIn(1, filteredItems.size)`（`:324`）。桌面 `StudySession.refs` 是 `val`，无追加方法，`jump` 限制在 `range` 内（`StudySession.kt:111-114`）。 | "刷完一遍继续下一轮"是两端都要改的**会话结构变更**，不是改个数字。 |
| 桌面首页目前**没有「继续上次」**（`App.kt:573-605` 只有开始练习、模拟考试、今日复习、导入）。顺序进度只在 `!exam && !setup.random && launch == null` 时创建（`SharedStudyPage.kt:420-421`）。 | 桌面的「继续上次」是新增功能，需要读 `progressMap()` 并解析成 `StudyLaunch`。 |
| `learning_entry.entry_id` **没有 UNIQUE 约束**，只有非唯一索引（`LearningState.sq:27`）。记录幂等靠 `(state_key, entry_key)` 主键，`entry_key` 由应用层拼成 `record:<id>#<ordinal>`。 | 想用数据库约束兜底"只结算一次"，需要新增 `3.sqm` 并跑迁移校验。 |
| `StudyStore.settleExam` 的事务**只包记录和错题，不含草稿清除**（`StudyStore.kt:107-125`）。 | 架构方案里"三件事同一事务"目前不成立，实施时要把草稿清除加进事务。 |
| 外部解析器回归 runner 是**独立 Gradle 工程**，通过 `srcDirs` 直接引用 `shared/core` 源码（`test/native-parser-regression/runner/build.gradle:29-40`）。 | 移动 `parser` 包会让 runner 编译失败，必须与模块拆分同一提交内修改 `srcDirs`。 |
| `StudyRecord`、`StudyAnswerResult`、`StudyRecordSummary` 定义在 `:shared:data` 的 `StudyModels.kt`，该文件只依赖 `Question` 与 `java.util.UUID`；`:shared:core` 内对这三个类型**零引用**（`rg` 核实）。 | 可以在定义端口之前先把三个类型迁到 `:shared:core`，让 `:shared:application` 从一开始就不依赖 `:shared:data`，全程不需要临时反向依赖。 |

---

## 文件结构总览

### 新增模块

```text
apps/android/shared/application/
  build.gradle.kts                       # KMP，androidTarget + jvm("desktop")，jvmAndAndroidMain
  src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/
    StudyQueries.kt                      # 首页、目录、记录的只读契约
    StudyCommands.kt                     # StartRandomPractice / EndPractice / SubmitExam / ConfirmImport
    ports/
      StudyRepositoryPort.kt             # 用例需要的读写接口，由 :shared:data 实现
      ClockPort.kt                       # 时钟，测试可替换
      SessionStorePort.kt                # 草稿读写
  src/desktopTest/kotlin/com/shiti/quiz/application/
    StartRandomPracticeTest.kt
    SubmitExamTest.kt
    InMemoryStudyRepository.kt           # 内存实现
apps/android/shared/importer/
  build.gradle.kts                       # KMP，接收 PDFBox / kxml2 依赖
  src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/importer/   # 从 shared/core 整体迁入
  src/androidMain/.../PdfTextExtractor.android.kt
  src/desktopMain/.../PdfTextExtractor.desktop.kt
```

### 修改文件（按阶段）

| 阶段 | 文件 | 改什么 |
| --- | --- | --- |
| 0 | `apps/android/gradle/libs.versions.toml`、`buildLogic/`（含 `convention/`）、`build.gradle.kts`、`settings.gradle.kts` | 版本目录与约定插件，去掉七个模块里的重复构建脚本 |
| 0 | `.editorconfig`、`.github/dependabot.yml`、`.github/workflows/android-quality.yml` | 统一编辑器约定；依赖更新提醒；CI 监听 `scripts/**`、`buildLogic/**`、`*.toml` |
| A | `settings.gradle.kts`、`:composeApp` 与 `:app` 的 `build.gradle.kts` | 注册新模块并加依赖 |
| A | `shared/data/.../LearningState.sq` + 新建 `3.sqm` | `entry_id` 加唯一索引（见任务 A3） |
| B | `compose/.../App.kt`、`app/.../ShitiAppShell.kt` | 四组导航、首页「直接开始」 |
| B | `shared/core/.../study/RandomPracticeQueue.kt`（新建） | 可循环的随机出题序列 |
| B | `compose/.../study/StudySession.kt`、`app/.../StudySessionController.kt` | 接入循环出题 |
| B | `compose/.../study/SharedStudyPage.kt`、`app/.../PracticeScreen.kt` | 「结束练习」按钮与结果页 |
| C | 移动 `shared/data/.../StudyModels.kt` 中三个学习类型到 `shared/core/.../study/` | 先于端口定义，保证 `application` 不依赖 `data` |
| C | `shared/data/build.gradle.kts`、`StudyStore.kt`、新增 `SqlStudyRepository.kt` | `data` 依赖 `application` 并实现 `StudyRepositoryPort` |
| C | `app/.../QuizRepository.kt` | `submitExam` 委托到用例 |
| D | `compose/.../records/RecordsWorkspace.kt`、`app/.../RecordDetailScreen.kt` | 改走查询契约 |
| D | `app/.../MainActivity.kt`、`desktopApp/.../Main.kt` | 宿主装配 |
| E | `app/.../QuizRepository.kt`、`StudySessionHost.kt` | 删除被用例取代的 `persistExamSettlement`；审计未引用代码 |
| F | `shared/data/build.gradle.kts`、新建 `shared/data/src/desktopTestFixtures/`、14 个测试文件 | 共享测试辅助，消除重复的 SQLite 启动代码 |
| F | 新建 `docs/universal/维护手册.md`；修改 `docs/universal/架构说明.md`、`docs/README.md`、`CONTRIBUTING.md` | 一页式维护入口；替换过期的迁移顺序；索引 |
| F | 新建 `.github/pull_request_template.md`、`scripts/check-pr.ps1`；修改 `.github/workflows/android-quality.yml` | PR 模板与提交说明校验 |
| F | 新建 `test/fixtures/README.md`、`scripts/verify-fixtures.ps1` | 夹具清单与完整性校验 |
| F | `scripts/run-local-gates.ps1` | 一条命令跑完所有本地门禁 |

---

## 阶段 0：工程基线

目标：先把构建脚本里的重复约定收口，再往里加两个新模块。**本阶段不改任何业务代码，也不改产物。** 完成后，新增一个 KMP 模块只需在 `build.gradle.kts` 里写一行 `plugins { id("shiti.kmp.library") }` 加自己的依赖。

当前基线（`rg` 核实）：`compileSdk = 34`、`minSdk = 26`、`jvmTarget = "17"`、`jvmAndAndroidMain by creating` 这几段在六个模块里各复制了一份；没有版本目录、约定插件、`.editorconfig`、依赖更新配置；CI 的路径过滤不包含 `scripts/**`。

### 任务 0.1：版本目录

**文件：** 新建 `apps/android/gradle/libs.versions.toml`；修改 `apps/android/build.gradle.kts` 与七个模块的 `build.gradle.kts`。

- [ ] **步骤 1：** 新建 `gradle/libs.versions.toml`。版本号取自当前各 `build.gradle.kts`，**不改任何版本**：

```toml
[versions]
agp = "8.5.2"
kotlin = "1.9.24"
compose = "1.6.11"
sqldelight = "2.0.2"
coroutines = "1.7.1"
okhttp = "4.12.0"
pdfbox = "3.0.7"
pdfboxAndroid = "2.0.27.0"
kxml2 = "2.3.0"
orgJson = "20240303"
jlatexmath = "1.0.7"
workRuntime = "2.9.1"

[libraries]
sqldelight-runtime = { module = "app.cash.sqldelight:runtime", version.ref = "sqldelight" }
sqldelight-android-driver = { module = "app.cash.sqldelight:android-driver", version.ref = "sqldelight" }
sqldelight-sqlite-driver = { module = "app.cash.sqldelight:sqlite-driver", version.ref = "sqldelight" }
coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
pdfbox = { module = "org.apache.pdfbox:pdfbox", version.ref = "pdfbox" }
pdfbox-android = { module = "com.tom-roush:pdfbox-android", version.ref = "pdfboxAndroid" }
kxml2 = { module = "net.sf.kxml:kxml2", version.ref = "kxml2" }
org-json = { module = "org.json:json", version.ref = "orgJson" }
jlatexmath = { module = "org.scilab.forge:jlatexmath", version.ref = "jlatexmath" }
androidx-work-runtime = { module = "androidx.work:work-runtime-ktx", version.ref = "workRuntime" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-multiplatform = { id = "org.jetbrains.kotlin.multiplatform", version.ref = "kotlin" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
jetbrains-compose = { id = "org.jetbrains.compose", version.ref = "compose" }
sqldelight = { id = "app.cash.sqldelight", version.ref = "sqldelight" }
```

- [ ] **步骤 2：** 根 `build.gradle.kts` 的 `plugins` 块改为 `alias(libs.plugins.xxx) version false` 形式（`xxx` 为 `[plugins]` 里的键名，中划线换点号）。
- [ ] **步骤 3：** 七个模块的 `build.gradle.kts` 中，硬编码坐标改为 `libs.xxx`。只替换坐标字面量，**不动** `sourceSets`、`android {}`、`sqldelight {}` 块，那些留给 0.2。
- [ ] **步骤 4：** 运行 `.\gradlew.bat help --offline` 确认脚本可解析，再跑 `.\gradlew.bat :shared:data:desktopTest :app:compileNativeDebugKotlin`。预期通过，且 `build` 产物与改动前无差异（可比较 `app/build/outputs/apk/native/debug/*.apk` 的字节数或哈希）。
- [ ] **步骤 5：提交。** `git commit -m "build: adopt version catalog"`

> Compose BOM（`2024.06.00`）、`material3`、`compose.desktop` 等若在上面的清单里没列全，步骤 1 时从各模块文件里补齐。原则是"搬位置，不升级"。

### 任务 0.2：约定插件

**文件：** 新建 `apps/android/buildLogic/settings.gradle.kts`、`buildLogic/convention/build.gradle.kts`、`buildLogic/convention/src/main/kotlin/`；修改根 `settings.gradle.kts` 与各模块 `build.gradle.kts`。

用 Gradle 官方推荐的 `includeBuild` 方式，避免 `buildSrc` 在任何改动后让全量缓存失效。

- [ ] **步骤 1：** 根 `settings.gradle.kts` 顶部追加 `pluginManagement { includeBuild("buildLogic") }`（放在已有的 `pluginManagement { repositories { … } }` 块内第一行）。
- [ ] **步骤 2：** 新建 `buildLogic/settings.gradle.kts`：

```kotlin
dependencyResolutionManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
rootProject.name = "buildLogic"
include(":convention")
```

- [ ] **步骤 3：** 新建 `buildLogic/convention/build.gradle.kts`：

```kotlin
plugins { `kotlin-dsl` }
group = "com.shiti.quiz.buildlogic"

java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("shitiKmpLibrary") { id = "shiti.kmp.library"; implementationClass = "ShitiKmpLibraryConventionPlugin" }
        register("shitiAndroidApplication") { id = "shiti.android.application"; implementationClass = "ShitiAndroidApplicationConventionPlugin" }
    }
}
```

`libs.android.gradlePlugin` 与 `libs.kotlin.gradlePlugin` 需在 0.1 的 toml 里补两条：

```toml
android-gradlePlugin = { module = "com.android.tools.build:gradle", version.ref = "agp" }
kotlin-gradlePlugin = { module = "org.jetbrains.kotlin:gradle-plugin", version.ref = "kotlin" }
```

- [ ] **步骤 4：** 新建 `buildLogic/convention/src/main/kotlin/ShitiKmpLibraryConventionPlugin.kt`：

```kotlin
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinAndroidPluginWrapper
import org.jetbrains.kotlin.gradle.plugin.KotlinMultiplatformPluginWrapper

class ShitiKmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply(KotlinMultiplatformPluginWrapper::class.java)
        pluginManager.apply("com.android.library")
        extensions.configure<KotlinMultiplatformExtension> {
            androidTarget()
            jvm("desktop")
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
            sourceSets {
                val jvmAndAndroidMain by creating {
                    dependsOn(getByName("commonMain"))
                    getByName("androidMain").dependsOn(this)
                    getByName("desktopMain").dependsOn(this)
                }
            }
        }
        extensions.configure<LibraryExtension> {
            compileSdk = 34
            defaultConfig { minSdk = 26 }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
        }
    }
}
```

- [ ] **步骤 5：** 先只迁一个模块验证。把 `shared/data/build.gradle.kts` 改为：

```kotlin
plugins {
    id("shiti.kmp.library")
    alias(libs.plugins.sqldelight)
}

kotlin {
    sourceSets {
        val commonMain by getting { dependencies { implementation(libs.sqldelight.runtime) } }
        val androidMain by getting { dependencies { implementation(libs.sqldelight.android.driver) } }
        val desktopMain by getting { dependencies { implementation(libs.sqldelight.sqlite.driver); implementation(libs.org.json) } }
        val jvmAndAndroidMain by getting { dependencies { api(project(":shared:core")) } }
        val commonTest by getting { dependencies { implementation(kotlin("test")) } }
        val desktopTest by getting { dependencies { implementation(kotlin("test-junit")) } }
    }
}
sqldelight { /* 原块不动 */ }
android { namespace = "com.shiti.quiz.shared.data" }
```

- [ ] **步骤 6：** 跑 `.\gradlew.bat :shared:data:desktopTest :app:compileNativeDebugKotlin`。若报 `The Default Kotlin Hierarchy Template was not applied` 以外的新告警，先修再继续。
- [ ] **步骤 7：** 其余五个 KMP 模块（`shared/core`、`shared/ai`、`shared/cloud`、`composeApp`，以及 A1 之后的 `shared/application`、`shared/importer`）按同样方式迁移。每迁一个跑一次对应模块的 `desktopTest`。
- [ ] **步骤 8：提交。** `git commit -m "build: add KMP library convention plugin"`

> **注意：** `composeApp` 额外应用了 `org.jetbrains.compose`，且 `desktopMain` 有 Compose 依赖，约定插件只管公共部分，Compose 相关依赖仍留在它自己的文件里。

### 任务 0.3：编辑器约定与依赖更新提醒

**文件：** 新建 `.editorconfig`、`.github/dependabot.yml`。

- [ ] **步骤 1：** 在仓库根新建 `.editorconfig`，内容以现有 `gradle.properties` 里的 `kotlin.code.style=official` 为准：

```ini
root = true

[*]
charset = utf-8
end_of_line = lf
insert_final_newline = true
trim_trailing_whitespace = true
indent_style = space
indent_size = 4

[*.{kt,kts}]
max_line_length = 140
ij_kotlin_allow_trailing_comma = true
ij_kotlin_allow_trailing_comma_on_call_site = true

[*.{yml,yaml,toml,json}]
indent_size = 2

[*.md]
trim_trailing_whitespace = false

[*.{bat,ps1}]
end_of_line = crlf
charset = utf-8-bom
```

> `*.ps1` 用 UTF-8 BOM 是因为仓库里 `run-external-regression.ps1` 曾因无 BOM 在 PowerShell 5.1 下解析失败（诊断报告 B-01）。这条约定把那次修复固化下来。

- [ ] **步骤 2：** 新建 `.github/dependabot.yml`：

```yaml
version: 2
updates:
  - package-ecosystem: gradle
    directory: /apps/android
    schedule:
      interval: monthly
    open-pull-requests-limit: 5
    groups:
      kotlin-and-compose:
        patterns: ["org.jetbrains.kotlin*", "org.jetbrains.compose*"]
      sqldelight:
        patterns: ["app.cash.sqldelight*"]
  - package-ecosystem: github-actions
    directory: /
    schedule:
      interval: monthly
```

- [ ] **步骤 3：提交。** `git commit -m "chore: add editorconfig and dependabot"`

### 任务 0.4：CI 触发范围

**文件：** `.github/workflows/android-quality.yml`。

- [ ] **步骤 1：** `pull_request.paths` 与 `push.branches` 下的 `paths` 两处列表，追加：

```yaml
      - "scripts/**"
      - "buildLogic/**"
      - "gradle/libs.versions.toml"
```

（路径相对于 `apps/android/` 工作目录；若 Actions 的 `paths` 需相对仓库根，则写成 `apps/android/buildLogic/**` 与 `apps/android/gradle/libs.versions.toml`。提交前用 `act` 或一次空 PR 验证是否触发。）

- [ ] **步骤 2：** 提交后开一个只改 `scripts/README.md`（新建一个空说明文件）的 PR，确认 `shared-and-desktop-tests` job 被触发；合并后删掉该文件。若未触发，把 `paths` 的三条改成相对仓库根的写法（`apps/android/buildLogic/**`、`apps/android/gradle/libs.versions.toml`）再试一次。两次都不触发时记录到风险表，不阻塞后续阶段。

- [ ] **步骤 3：提交。** `git commit -m "ci: watch build logic and scripts"`

### 任务 0.5：大文件拆分原则

**本任务不产出代码**，只定规则，后续阶段按规则拆。当前体量：`ImportScreen.kt` 5310 行、`PracticeScreen.kt` 4487 行、`QuizBackupManager.kt` 2091 行、`MeScreen.kt` 1907 行、`StudySessionController.kt` 1838 行、`App.kt` 1008 行。

| 规则 | 说明 |
| --- | --- |
| 改哪个文件，就拆哪个文件 | 不做独立的"大拆分"提交。阶段 B 改 `PracticeScreen.kt` 时顺手把「结束练习」按钮及其对话框拆到 `practice/PracticeExitDialog.kt`。 |
| 拆出来的文件必须有单一职责 | 以"这段代码为什么存在"命名，不以"这段代码在屏幕哪里"命名。`PracticeExitDialog.kt`、`RandomPracticeLauncher.kt` 是好名字；`PracticeScreenPart2.kt` 不是。 |
| Compose 屏幕文件不超过 800 行 | 超过就按"状态 + 事件"拆成 `XxxScreen.kt`（组合）与 `XxxState.kt`（`remember` 与回调）。不强制一次性达标，每次改动净减即可。 |
| `state/` 下的控制器不超过 1200 行 | 超过就按业务动作拆。`StudySessionController` 可拆出 `PracticeSubmission.kt`、`ExamSettlement.kt`、`SequentialProgress.kt`，通过 Kotlin 扩展函数或拆分 Host 接口实现。 |
| 新文件一律小于 400 行 | 这是新增代码的门槛，已在边界检查脚本里断言。 |

在任务 E3 的 `check-boundaries.ps1` 里追加一段，对**本次提交新增的 `.kt` 文件**检查行数：

```powershell
$changed = git diff --name-only --diff-filter=A origin/main...HEAD -- '*.kt'
foreach ($rel in $changed) {
    $full = Join-Path $root $rel
    if ((Test-Path -LiteralPath $full) -and ((Get-Content -LiteralPath $full).Count -gt 400)) {
        $script:violations.Add("$rel 超过 400 行，请按职责拆分")
    }
}
```

---

## 阶段 A：依赖边界与数据库约束

目标：两个新模块能编译，`entry_id` 有唯一约束，解析器回归套件仍然通过。**本阶段不改变任何用户可见行为。**

### 任务 A1：建立 `:shared:application` 骨架

**文件：** 新建 `apps/android/shared/application/build.gradle.kts`；修改 `apps/android/settings.gradle.kts`。

- [ ] **步骤 1：** 在 `settings.gradle.kts` 末尾追加 `include(":shared:application")`。
- [ ] **步骤 2：** 新建 `build.gradle.kts`。阶段 0 已有约定插件，整个文件只有：

```kotlin
plugins { id("shiti.kmp.library") }

kotlin {
    sourceSets {
        val jvmAndAndroidMain by getting { dependencies { api(project(":shared:core")) } }
        val commonTest by getting { dependencies { implementation(kotlin("test")) } }
        val desktopTest by getting { dependencies { implementation(kotlin("test-junit")) } }
    }
}
android { namespace = "com.shiti.quiz.shared.application" }
```

**不要**依赖 `:shared:data`，这是边界检查的关键。
- [ ] **步骤 3：** 新建 `DataMarker.kt`（照 `shared/data/src/commonMain/.../DataMarker.kt`）避免空模块警告。
- [ ] **步骤 4：** 运行 `.\gradlew.bat :shared:application:compileKotlinDesktop`，预期 `BUILD SUCCESSFUL`。

### 任务 A2：把文件解析迁到 `:shared:importer`

**文件：** 新建 `apps/android/shared/importer/build.gradle.kts`；移动 `shared/core/src/*/kotlin/com/shiti/quiz/core/importer/{parser,assets,score,validate}` 与 `ImportStrategyScorer.kt`；修改 `shared/core/build.gradle.kts`、`test/native-parser-regression/runner/build.gradle`。

- [ ] **步骤 1：** 新建 `importer/build.gradle.kts`，用约定插件承接 KMP 结构，自己只声明文件解析依赖：

```kotlin
plugins { id("shiti.kmp.library") }

kotlin {
    sourceSets {
        val androidMain by getting { dependencies { implementation(libs.pdfbox.android) } }
        val desktopMain by getting { dependencies { implementation(libs.kxml2); implementation(libs.pdfbox) } }
        val jvmAndAndroidMain by getting { dependencies { api(project(":shared:core")) } }
    }
}
android { namespace = "com.shiti.quiz.shared.importer" }
```

`shared/core/build.gradle.kts` 删掉 PDFBox / kxml2 依赖。
- [ ] **步骤 2：** 用 `git mv` 移动源码目录。`importer/model/ImportModels.kt` **留在 `:shared:core`**（领域模型），只移 `parser`、`assets`、`score`、`validate` 和 `ImportStrategyScorer.kt`。
- [ ] **步骤 3：** 修改 `runner/build.gradle:32-37`，在 `srcDirs` 中追加 `'../../../apps/android/shared/importer/src/jvmAndAndroidMain/kotlin'` 和 `'../../../apps/android/shared/importer/src/desktopMain/kotlin'`。
- [ ] **步骤 4：** 给 `:app`、`:composeApp`、`:desktopApp` 的 `build.gradle.kts` 加 `implementation(project(":shared:importer"))`。
- [ ] **步骤 5：** 运行 `.\gradlew.bat :shared:core:desktopTest :shared:data:desktopTest :composeApp:desktopTest :app:compileNativeDebugKotlin`，预期全部 `BUILD SUCCESSFUL`。
- [ ] **步骤 6：** 在 `test/native-parser-regression/` 下运行 `powershell -ExecutionPolicy Bypass -File .\run-external-regression.ps1`，预期输出 `73 用例全部通过`、退出码 `0`。

> **回退：** 此任务是纯移动，`git revert` 整个提交即可。若步骤 6 失败而其他通过，单独检查 `runner/build.gradle` 的路径是否为正斜杠。

### 任务 A3：给 `entry_id` 加唯一索引

**文件：** 修改 `shared/data/src/commonMain/sqldelight/com/shiti/quiz/data/LearningState.sq`；新建同目录下的 `3.sqm`。**不新增、不修改 `databases/` 下的任何文件**——`1.db` 是 v1 基线快照，按仓库约定永久不动（见 `docs/代码修复-2026-11-21-第二轮.md`："原 `1.db` 基线未改"）。

- [ ] **步骤 1：** 在 `LearningState.sq` 的 `learning_entry` 定义末尾（第 27 行后）追加：

```sql
CREATE UNIQUE INDEX learning_entry_record_id ON learning_entry(state_key, entry_id) WHERE entry_id IS NOT NULL;
```

- [ ] **步骤 2：** 新建 `3.sqm`：

```sql
CREATE UNIQUE INDEX learning_entry_record_id
ON learning_entry(state_key, entry_id)
WHERE entry_id IS NOT NULL;
```

- [ ] **步骤 3：** **先在测试里制造历史重复数据**。新建 `shared/data/src/desktopTest/.../RecordIdUniquenessTest.kt`：

```kotlin
class RecordIdUniquenessTest {
    @Test fun duplicateRecordIdAcrossOrdinalsIsRejectedBySchema() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)
        val learning = NormalizedStudyState(database)
        learning.insertRecord(StudyRecord(id = "dup", title = "第一次"))
        // 同一记录 ID 再次插入应被 insertRecord 的 hasRecord 拦下，而不是撞唯一索引
        assertFalse(learning.insertRecord(StudyRecord(id = "dup", title = "第二次")))
        assertEquals(1, StudyStore(database).records().size)
        driver.close()
    }
}
```

运行 `.\gradlew.bat :shared:data:desktopTest --tests "*RecordIdUniquenessTest"`，预期 `PASS`。

- [ ] **步骤 4：审计历史数据（停止点 1/3）。** 用前置条件 P5 准备的真实库副本，先复制一份再查，不碰原文件：

```powershell
$src = '.reports/drafts/refactor-baseline/user-db/quiz.sqlite'
$copy = '.reports/drafts/refactor-baseline/user-db/audit-copy.sqlite'
Copy-Item -LiteralPath $src -Destination $copy -Force
sqlite3 $copy "SELECT state_key, entry_id, COUNT(*) AS n FROM learning_entry WHERE entry_id IS NOT NULL GROUP BY state_key, entry_id HAVING COUNT(*) > 1;"
```

预期**无输出**（零行）。

- 无输出：删除 `audit-copy.sqlite`，继续步骤 5。
- 有输出：**停止**。这说明历史上同一记录 ID 被写成了多行，直接加唯一索引会让这些用户的升级失败。此时把查询结果保存到 `.reports/drafts/refactor-baseline/duplicate-record-ids.txt`，回到 `NormalizedStudyState.insertRecord` 与 `saveArray` 设计去重迁移（合并 `entry_key` 不同的同 ID 行，保留 `position` 最小的那条），补进 `3.sqm` 并写迁移测试后，重新从本步骤开始。不得用"先删重复行再加索引"的方式绕过。
- [ ] **步骤 5：** 确认无重复后，运行 `.\gradlew.bat :shared:data:generateSqlDelightInterface :shared:data:verifyCommonMainQuizDatabaseMigration`，预期两条都 `BUILD SUCCESSFUL`。`verifyCommonMainQuizDatabaseMigration` 的做法是：从 `1.db` 出发依次应用 `1.sqm`、`2.sqm`、`3.sqm`，再把结果与 `.sq` 文件推出的 schema 比对，所以**先生成接口再校验**的顺序不能反。若校验失败，报错会指出不一致的表或索引名，据此修 `3.sqm`，不要去改 `.db`。
- [ ] **步骤 6：** `git status` 确认 `databases/` 下没有改动。若出现了 `2.db` 或 `3.db`，是误生成，删掉。

> **回退：** SQLite 不支持删索引的 down migration，而且回退并不完全无损：已升级到带该索引的用户库，索引会留在库里；旧代码的 `NormalizedStudyState.saveArray` 只靠 `hasRecord` 判断幂等，若它在某种路径下写出重复 `entry_id`，会被这个残留索引以 `SQLiteConstraintException` 拒绝。因此：
>
> - **本任务提交后、下一版本发布前**：直接 `git revert`，此时还没有用户库被升级，无损。
> - **已发布给用户后**：不要回退代码；改为在后续版本里前向修复。这正是把 A3 放在阶段 A、先于所有功能改动的原因——它必须在任何用户拿到新版本之前完成审计。

---

## 阶段 B：四组导航与「直接开始」

目标：学生打开应用能看到「刷题｜题库｜复习｜我的」，点「直接开始」随机出题、不限题数、随时结束。**本阶段允许暂时绕过应用层，直接在现有 Store 上改**，阶段 C 再收口。

### 任务 B1：共享的循环随机出题序列

**文件：** 新建 `shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/RandomPracticeQueue.kt`；新建测试 `shared/core/src/desktopTest/.../study/RandomPracticeQueueTest.kt`。

这是两端共用的纯逻辑，不依赖数据库。

- [ ] **步骤 1：写失败的测试。**

```kotlin
class RandomPracticeQueueTest {
    @Test fun cyclesWhenPoolIsExhausted() {
        val queue = RandomPracticeQueue(pool = listOf("a", "b", "c"), seed = 42L)
        val drawn = List(7) { queue.next() }
        assertEquals(7, drawn.size)
        assertEquals(setOf("a", "b", "c"), drawn.take(3).toSet())        // 第一轮不重复
        assertEquals(setOf("a", "b", "c"), drawn.drop(3).take(3).toSet()) // 第二轮重新洗牌
        assertEquals(7, drawn.mapIndexed { i, v -> i to v }.distinct().size) // 同一位置序列不重复
    }

    @Test fun emptyPoolReturnsNull() {
        assertNull(RandomPracticeQueue(emptyList(), 1L).next())
    }

    @Test fun poolOfOneKeepsReturningIt() {
        val queue = RandomPracticeQueue(listOf("only"), 1L)
        assertEquals(listOf("only", "only", "only"), List(3) { queue.next() })
    }
}
```

运行 `.\gradlew.bat :shared:core:desktopTest --tests "*RandomPracticeQueueTest"`，预期**编译失败**（类不存在）。

- [ ] **步骤 2：最小实现。**

```kotlin
package com.shiti.quiz.core.study

import kotlin.random.Random

/** 每轮把整个池洗牌后依次出题，池空时自动开始下一轮；不限总题数。 */
class RandomPracticeQueue<T>(private val pool: List<T>, seed: Long) {
    private val random = Random(seed)
    private var round: List<T> = pool.shuffled(random)
    private var cursor = 0

    fun next(): T? {
        if (pool.isEmpty()) return null
        if (cursor >= round.size) { round = pool.shuffled(random); cursor = 0 }
        return round[cursor++]
    }
}
```

- [ ] **步骤 3：** 重跑测试，预期 `PASS`。
- [ ] **步骤 4：提交。** `git commit -m "feat(core): add cycling random practice queue"`

### 任务 B2：Android 导航改为四组

**文件：** `apps/android/app/src/native/java/com/shiti/quiz/ui/app/ShitiAppShell.kt`；新建 `app/src/testNative/.../ui/app/RouteSnapshotCompatibilityTest.kt`。

- [ ] **步骤 1：先写旧格式解码测试。** `AppRouteSnapshot.encode()` 用 `tab.name` 持久化到 `rememberSaveable`，进程被杀后恢复时按名字匹配（`decodeRouteSnapshot`，176–185 行）。改名前先锁住旧字面量：

```kotlin
class RouteSnapshotCompatibilityTest {
    @Test fun legacySnapshotNamesStillDecodeAfterRename() {
        // 旧版本写出的快照：Home、Practice、Import 都是改名前的枚举名
        assertEquals(MainTab.Study, decodeRouteSnapshot("Home\u001F\u001F")?.tab)
        assertEquals(MainTab.Practice, decodeRouteSnapshot("Practice\u001Fbank-1\u001F")?.tab)
        assertEquals(MainTab.Import, decodeRouteSnapshot("Import\u001F\u001F")?.tab)
        assertEquals(MainTab.BankList, decodeRouteSnapshot("BankList\u001Fbank-2\u001F")?.tab)
        assertEquals("bank-2", decodeRouteSnapshot("BankList\u001Fbank-2\u001F")?.bankId)
    }
}
```

运行 `.\gradlew.bat :app:testNativeDebugUnitTest --tests "*RouteSnapshotCompatibilityTest"`，此时 `Study` 尚不存在，**预期编译失败**。

- [ ] **步骤 2：** 修改 `MainTab` 枚举（105–133 行）：
  - `Home("首页")` → `Study("刷题")`
  - `Practice("练习")` 去掉底栏标记（`showInBottomBar = false`），**作为子页保留**，`PracticeScreen` 及其全部入口不变
  - `Import("导入")` 去掉底栏标记，**页面保留**，由 `BankList` 标题栏按钮 + 首页空库按钮进入（见步骤 6、7）
  - 新增 `Review("复习")`，`showInBottomBar = true`（放在 `BankList` 与 `Me` 之间）
  - `BankList("题库管理")` → 改标题 `BankList("题库")`，设 `showInBottomBar = true`；**枚举名不变**，避免多余兼容
  - `Me("我的")` 保持

- [ ] **步骤 3：** 在 `decodeRouteSnapshot` 的 `MainTab.entries.firstOrNull { it.name == name }` 之前加兼容映射：

```kotlin
private val legacyTabNames = mapOf(
    "Home" to MainTab.Study
    // 其余旧名与新名一致，无需映射。今后再改枚举名时在此追加一行。
)
val tab = legacyTabNames[name] ?: MainTab.entries.firstOrNull { it.name == name } ?: return null
```

- [ ] **步骤 4：** 重跑步骤 1 的测试，预期 `PASS`。
- [ ] **步骤 5：** `fallbackBackTarget()`（135–161 行）新增映射：`Review → null`；`Practice`、`Import`、`WrongBook`、`Favorites`、`Records` 改为返回各自的上级（`Practice → Study`，`Import → BankList`，其余三个 → `Review`）。
- [ ] **步骤 6：** 底栏顺序由枚举声明顺序决定，确认 `Study`、`BankList`、`Review`、`Me` 的相对顺序正确。
- [ ] **步骤 7：** 在 `MainTab.Review` 分支放一个简单的 `ReviewHubScreen`（新建，内部用三个 `TabRow` 页签承载现有 `WrongBookScreen`、`FavoriteScreen`、`RecordsScreen`，用 `rememberSaveable` 记住当前页签）。**三个 Screen 的实现与回调签名都不改**，只是换个容器。
- [ ] **步骤 8：接通新入口。** 在 `BankListScreen` 标题栏加「导入题库」按钮，`onClick = { navigateTo(MainTab.Import) }`；`HomeScreen` 空库态的 `onGoImport` 已经指向 `MainTab.Import`，确认不丢。
- [ ] **步骤 9：** 运行 `.\gradlew.bat :app:testNativeDebugUnitTest :app:assembleNativeDebug`，预期通过。
- [ ] **步骤 10：R1 核对。** 对照下表，逐项确认旧入口都有新去处：

| 旧入口 | 新去处 |
| --- | --- |
| 底栏「首页」 | 底栏「刷题」（`MainTab.Study`） |
| 底栏「练习」 | 刷题首页的「直接开始」「继续上次」「按范围练」三个按钮，以及题库详情「练这个题库」 |
| 底栏「导入」 | 题库页右上「导入题库」、刷题首页空库态「导入第一份题库」 |
| 首页快捷区「错题本」「收藏夹」「学习记录」 | 底栏「复习」下的三个页签 |
| 首页快捷区「题库管理」 | 底栏「题库」 |

- [ ] **步骤 11：提交。** `git commit -m "refactor(android): four-tab navigation"`

### 任务 B3：桌面导航改为四组

**文件：** `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt`。

- [ ] **步骤 1：** `NavSection`（77–81 行）改为 `STUDY("刷题")`、`LIBRARY("题库")`、`REVIEW("复习")`、`SYSTEM("我的")`。
- [ ] **步骤 2：** `AppPage`（83–97 行）调整归属：`Home("刷题首页")`、`Practice("按范围练")`、`Exam("模拟考试")` → `STUDY`；`Collections("错题本")`、`Records("学习记录")` → `REVIEW`；`Banks`、`Search`、`Import`、`Document` → `LIBRARY`；`Settings`、`Cloud`、`Format`、`About` → `SYSTEM`。
- [ ] **步骤 3：** 侧栏渲染（364–391 行）按新枚举自动分组，无需改动逻辑。
- [ ] **步骤 4：** 运行 `.\gradlew.bat :composeApp:desktopTest`，预期 `DesktopUiFlowTest` 等通过。若有测试断言旧标题文本，更新断言。
- [ ] **步骤 5：提交。** `git commit -m "refactor(desktop): four-section navigation"`

### 任务 B4：两端「直接开始」随机练习

这是本阶段最核心的改动，分 Android 和桌面两部分。

**Android 文件：** `StudySessionController.kt`、`PracticeScreen.kt`、`HomeScreen.kt`、`ShitiAppShell.kt`。

- [ ] **步骤 1：写失败测试。** 在 `app/src/testNative/.../state/QuizRepositoryStudyBoundaryTest.kt` 追加：

```kotlin
@Test fun randomPracticeContinuesAfterPoolIsExhausted() = withRepository { repository ->
    importBank(repository, "库", List(3) { i -> singleChoice("q$i", "题$i") })
    assertTrue(repository.startUnlimitedRandomPractice())
    repeat(3) {
        assertTrue(repository.submitCurrentPracticeAnswer(listOf("A")))
        assertTrue(repository.nextQuestion())
    }
    // 第 4 题应来自新一轮，而不是停在末尾
    assertEquals(4, repository.practiceAnsweredCount())
    assertTrue(repository.currentPracticeQuestion() != null)
    repository.endPracticeSession()
    assertEquals(4, repository.studyRecords.single().total)
}
```

运行 `.\gradlew.bat :app:testNativeDebugUnitTest --tests "*QuizRepositoryStudyBoundaryTest"`，预期编译失败。

- [ ] **步骤 2：** 在 `StudySessionController` 新增状态与方法：

```kotlin
private var randomQueue: RandomPracticeQueue<PracticeQuestionSource>? = null
private var randomPool: List<PracticeQuestionSource> = emptyList()

/** 不限题数的随机练习：排除已斩题，优先未练题。 */
fun startUnlimitedRandomPractice(sourceItems: List<PracticeQuestionSource>? = null): Boolean {
    if (!host.flushPendingInk()) return false
    val pool = (sourceItems ?: activePracticePoolSources()).filter { it !in slashedKeys() }
    if (pool.isEmpty()) return false
    val practiced = practicedQuestionKeys()
    val (unseen, seen) = pool.partition { practiceHistoryKey(it.bankId, it.question.id) !in practiced }
    randomPool = unseen + seen
    randomQueue = RandomPracticeQueue(randomPool!!, System.currentTimeMillis())
    practiceQuestions = listOf(randomQueue!!.next()!!)
    practiceIndex = 0
    // 复用 startPracticeSession 的会话初始化逻辑（368–378 行），practiceSequentialBankId 置空
    initializePracticeSession(randomize = true, recordId = "practice_${UUID.randomUUID()}")
    return true
}

fun extendRandomPractice(): Boolean {
    val queue = randomQueue ?: return false
    val next = queue.next() ?: return false
    practiceQuestions = practiceQuestions + next
    return true
}
```

把 `startPracticeSession` 中 372–377 行的六条赋值（`practiceStartedAt`、`practiceRecordId`、四个 `practiceSequential*` 置空）原样抽成 `initializePracticeSession()`，两处共用。抽完后 `startPracticeSession` 的行为逐字段不变，现有 `AndroidBankStudyLaunchTest` 必须原样通过。

- [ ] **步骤 3：** 修改 `nextQuestion()`（472–479 行）：当 `randomQueue != null` 且 `practiceIndex == practiceQuestions.lastIndex` 时，先调 `extendRandomPractice()` 再前进。
- [ ] **步骤 4：** 在 `HomeScreen.kt` 加「直接开始」按钮，`onClick = { if (QuizRepository.startUnlimitedRandomPractice()) navigateRoot(MainTab.Practice) }`。
- [ ] **步骤 5：** **复用现有退出对话框，不新造一条退出路径。** `PracticeScreen.kt:3626` 的退出对话框已经处理"笔迹未保存则拦截 → 询问 → 保存退出"全流程。只改它的文案分支：`randomQueue != null` 时标题显示「结束练习？」、确认按钮显示「结束并保存」，确认动作仍走现有的 `onSaveAndExit` → `endPracticeSession()` → `navigateRoot(MainTab.Study)`。顶部退出按钮的 `contentDescription` 在随机模式下改为「结束练习」。
- [ ] **步骤 6：** 重跑步骤 1 的测试，预期 `PASS`。
- [ ] **步骤 7：提交。** `git commit -m "feat(android): unlimited random practice"`

**桌面文件：** `StudySession.kt`、`SharedStudyPage.kt`、`App.kt`。

- [ ] **步骤 8：写失败测试。** 在 `composeApp/src/desktopTest/.../study/StudySessionTest.kt` 追加：

```kotlin
@Test fun randomSessionCanBeExtended() {
    val refs = (1..3).map { StudyQuestionRef("b", "库", question = Question(id = "q$it", type = QuestionType.SINGLE, question = "题", answer = listOf("A"))) }
    var session = StudySession.create(refs, StudyMode.INSTANT, random = true, seed = 7L)
    repeat(3) { session = session.submitAt(it) { r, _ -> evaluateStudyAnswer(r, listOf("A")) } }
    session = session.extend()
    assertEquals(4, session.refs.size)
    assertTrue(session.index < session.refs.lastIndex)
}
```

运行 `.\gradlew.bat :composeApp:desktopTest --tests "*StudySessionTest"`，预期编译失败。

- [ ] **步骤 9：** `StudySession` 新增字段与工厂：

```kotlin
// 构造器追加
val randomQueue: RandomPracticeQueue<StudyQuestionRef>? = null,
val random: Boolean = false

// companion object 追加
fun createRandom(pool: List<StudyQuestionRef>, scopeLabel: String, batchSize: Int, seed: Long): StudySession {
    require(pool.isNotEmpty()) { "没有可用于本次学习的题目。" }
    val queue = RandomPracticeQueue(pool, seed)
    val first = listOf(queue.next()!!)
    val base = create(first, StudyMode.INSTANT, scopeLabel, batchSize)
    return base.copy(random = true, randomQueue = queue)
}

// 类内追加
fun extend(): StudySession {
    if (!random) return this
    val next = randomQueue?.next() ?: return this
    return copy(refs = refs + next, questionScores = questionScores + nextQuestionScore(next))
}
```

`create` 现有签名里已有 `typeScores`，`nextQuestionScore` 按 `typeScores[next.question.type]` 取值。

- [ ] **步骤 10：** `SharedStudyPage.kt` 的「下一题」按钮（626 行）条件从 `active.index < last` 改为 `active.index < last || active.random`，点击时若已到末尾先调 `session = session.extend()`。
- [ ] **步骤 11：** `App.kt` 的 `HomeWorkspace` 加「直接开始」按钮，`onClick = { onRandomPractice(defaultBankId) }`；`ShitiSharedApp` 新增 `randomPractice` 函数，用 `StudySession.createRandom` 构造后导航到 `Practice` 页并把 session 作为路由参数传入。
- [ ] **步骤 12：** `SharedStudyPage` 在随机模式下把「暂存退出」（670 行）文案改为「结束练习」，行为走现有 `exitPracticeHalfway`。
- [ ] **步骤 13：** 重跑步骤 8 的测试，预期 `PASS`。再跑 `.\gradlew.bat :composeApp:desktopTest` 全量。
- [ ] **步骤 14：提交。** `git commit -m "feat(desktop): unlimited random practice"`

### 任务 B5：桌面「继续上次」

**文件：** `compose/home/HomeSnapshot.kt`、`App.kt`、`SharedStudyPage.kt`。

- [ ] **步骤 1：** `HomeSnapshot` 追加字段 `resumableProgress: ResumableProgress?`，其中 `data class ResumableProgress(val key: String, val nextIndex: Int, val recite: Boolean, val bankName: String)`。
- [ ] **步骤 2：** `loadHomeSnapshot` 读取 `store.progressMap()` 和 `store.progressMap(recite = true)`，按 `bankName` 解析 `key` 中的 `bankId`，取 `nextIndex` 最小的一条作为 `resumableProgress`。
- [ ] **步骤 3：** `HomeWorkspace` 在有 `resumableProgress` 时，主按钮变为「继续上次」，`onClick = { onPractice(resumableProgress.bankId) }`；**原「开始练习」按钮保留**，降为次按钮放在旁边，行为不变（进入练习设置页，可从头开始或换范围）。没有进度时布局与现在完全一致。
- [ ] **步骤 4：** `SharedStudyPage` 已有 `start = "last"` 的进度恢复逻辑（`loadStudySetup` 78 行），确认 `launch == null && !random` 时能读到。
- [ ] **步骤 5：** 在 `HomeSnapshotTest` 加用例验证有进度时 `resumableProgress` 非空。
- [ ] **步骤 6：提交。** `git commit -m "feat(desktop): resume last sequential practice"`

---

## 阶段 C：共享应用层接管写入

目标：`SubmitExam` 用例成为两端交卷的唯一路径。**这是验证整套架构的样板，后续其他写入按同样方式迁。**

### 任务 C0：把学习类型迁到 `:shared:core`

**文件：** 新建 `shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/StudyRecord.kt`；修改 `shared/data/.../StudyModels.kt`。

先做这一步，端口就能只引用 `:shared:core`，`:shared:application` 全程不依赖 `:shared:data`。三个类型只依赖 `Question`（已在 core）与 `java.util.UUID`，字段不动。

- [ ] **步骤 1：** 新建 `core/study/StudyRecord.kt`，包名 `com.shiti.quiz.core.study`，把三个数据类原样迁入：

```kotlin
package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.Question
import java.util.UUID

public data class StudyAnswerResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val earnedScore: Double? = null,
    val maxScore: Double? = null,
    val autoScored: Boolean = true,
    val sourceBankId: String? = null,
    val sourceBankName: String? = null
)

public data class StudyRecord(
    val id: String = UUID.randomUUID().toString(),
    val bankId: String? = null,
    val bankName: String = "全部题库",
    val source: String = "练习",
    val title: String = "学习记录",
    val total: Int = 0,
    val correct: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val durationSeconds: Int? = null,
    val autoSubmitted: Boolean = false,
    val startedAt: Long? = null,
    val earnedScore: Double? = null,
    val totalScore: Double? = null,
    val questionResults: List<StudyAnswerResult> = emptyList(),
    val scopeType: String? = null,
    val scopeName: String? = null
)

public data class StudyRecordSummary(
    val id: String,
    val bankId: String?,
    val title: String,
    val source: String,
    val total: Int,
    val correct: Int,
    val timestamp: Long
)
```

- [ ] **步骤 2：** 在原 `StudyModels.kt` 位置加**无注解**的别名。它们不是"过渡期兼容"，而是 `com.shiti.quiz.data` 包对这个类型的正式再导出，与 `StudyModels.kt` 里已有的 `public typealias WrongEntry = com.shiti.quiz.core.study.WrongEntry` 是同一做法：

```kotlin
public typealias StudyAnswerResult = com.shiti.quiz.core.study.StudyAnswerResult
public typealias StudyRecord = com.shiti.quiz.core.study.StudyRecord
public typealias StudyRecordSummary = com.shiti.quiz.core.study.StudyRecordSummary
```

- [ ] **步骤 3：** 运行 `.\gradlew.bat :shared:data:desktopTest :composeApp:desktopTest :app:compileNativeDebugKotlin`，预期全部通过。32 个现有引用文件**一个都不用改**，`:shared:core` 内部用新包名。
- [ ] **步骤 4：提交。** `git commit -m "refactor(core): move study record models into shared core"`

### 任务 C1：定义端口与用例

**文件：** 新建 `shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/ports/StudyRepositoryPort.kt`、`StudyCommands.kt`。

- [ ] **步骤 1：** 定义端口（只写用例需要的方法）：

```kotlin
package com.shiti.quiz.application.ports

import com.shiti.quiz.core.study.StudyRecord

/** 应用层对学习存储的全部需求；实现方保证 settleExam 内部的原子性。 */
interface StudyRepositoryPort {
    /** 同一事务内：写记录、更新错题、清除匹配的考试草稿。已存在同 ID 记录时返回 false 且不改动其他数据。 */
    fun settleExam(record: StudyRecord, draftKey: String?): Boolean
    fun hasRecord(id: String): Boolean
}
```

> 端口只引用 `:shared:core`。`application/build.gradle.kts` 的依赖保持 `api(project(":shared:core"))`，**不要**加 `:shared:data`。

- [ ] **步骤 2：** `StudyCommands.kt`：

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

public class SubmitExam(private val repository: StudyRepositoryPort) {
    /** 返回已落盘的记录；重复提交返回首次结果。 */
    public operator fun invoke(record: StudyRecord, draftKey: String?): Result =
        if (repository.hasRecord(record.id)) Result.AlreadySettled(record)
        else if (repository.settleExam(record, draftKey)) Result.Settled(record)
        else Result.StorageFailure

    public sealed class Result {
        public data class Settled(val record: StudyRecord) : Result()
        public data class AlreadySettled(val record: StudyRecord) : Result()
        public object StorageFailure : Result()
    }
}
```

### 任务 C2：数据层实现端口，把草稿清除加进事务

**文件：** 修改 `shared/data/build.gradle.kts`、`StudyStore.kt`；新建 `shared/data/.../SqlStudyRepository.kt`。

C0 已把类型迁到 core，这里 `:shared:data` 直接依赖 `:shared:application` 来实现端口。Gradle 方向为 `data → application → core`，应用层不反向依赖数据层。

- [ ] **步骤 0：** `shared/data/build.gradle.kts` 的 `jvmAndAndroidMain` 依赖块加 `implementation(project(":shared:application"))`。

- [ ] **步骤 1：写失败测试。** 新建 `shared/data/src/desktopTest/.../SqlStudyRepositoryTest.kt`：

```kotlin
class SqlStudyRepositoryTest {
    @Test fun settleExamRemovesMatchingDraftAndKeepsOthers() = withDatabase { database ->
        val settings = SettingsStore(database)
        settings.set("exam_draft", "{\"session\":\"A\"}")
        settings.set("exam_draft_other", "{\"session\":\"B\"}")
        val repository = SqlStudyRepository(database)
        val record = StudyRecord(id = "exam-1", source = "考试")
        assertTrue(repository.settleExam(record, draftKey = "exam_draft"))
        assertNull(settings.value("exam_draft", null))
        assertEquals("{\"session\":\"B\"}", settings.value("exam_draft_other", null))
        assertTrue(repository.hasRecord("exam-1"))
    }

    @Test fun repeatedSettlementIsIdempotent() = withDatabase { database ->
        val repository = SqlStudyRepository(database)
        val record = StudyRecord(id = "exam-2", source = "考试")
        assertTrue(repository.settleExam(record, null))
        assertFalse(repository.settleExam(record.copy(title = "改名"), null))
        assertEquals("学习记录", StudyStore(database).records().single().title)
    }
}
```

- [ ] **步骤 2：** 新建 `SqlStudyRepository.kt`：

```kotlin
package com.shiti.quiz.data

import com.shiti.quiz.application.ports.StudyRepositoryPort

/** 事务由调用方提供：桌面端传 database.transaction，Android 端传 AndroidQuizStorage.transact（串行 + 故障注入）。 */
class SqlStudyRepository(
    private val database: QuizDatabase,
    private val transact: ((() -> Unit) -> Unit) = { body -> database.transaction(body) }
) : StudyRepositoryPort {
    override fun settleExam(record: StudyRecord, draftKey: String?): Boolean {
        var saved = false
        var conflict = false
        transact {
            val learning = NormalizedStudyState(database)
            if (learning.hasRecord(record.id)) { conflict = true; return@transact }
            StudyStore(database).applyAnswerChanges(record)
            learning.insertRecord(record)
            if (draftKey != null) database.learningStateQueries.deleteLearningDraft(draftKey)
            saved = true
        }
        return if (conflict) false else saved
    }

    override fun hasRecord(id: String) = NormalizedStudyState(database).hasRecord(id)
}
```

把 `StudyStore.settleExam` 中错题更新那段（`:112-122`）抽成 `internal fun applyAnswerChanges(record)`，供两处调用。

- [ ] **步骤 3：** `StudyStore.settleExam` 改为委托：`return SqlStudyRepository(database).settleExam(record, draftKey = null)`。旧调用方行为不变。
- [ ] **步骤 4：** 跑 `.\gradlew.bat :shared:data:desktopTest`，预期全部通过。
- [ ] **步骤 5：提交。** `git commit -m "feat(data): settle exam with draft in one transaction"`

> 这一步之后 `:shared:data` 既依赖 `:shared:application`（实现端口），又被 `:composeApp` 和 `:app` 依赖。依赖图仍是无环的 `core ← application ← data ← {composeApp, app}`。

### 任务 C3：Android 交卷接到用例

**文件：** `app/src/native/.../state/QuizRepository.kt`、`data/AndroidQuizStorage.kt`、`StudySessionController.kt`；修改测试 `app/src/testNative/.../state/QuizRepositoryExamPersistenceTest.kt`。

**先看清一个坑。** 现有的故障注入 `OneFailedWriteContext` 是通过包装 `Context`、拦截 `AndroidQuizStorage.open(context)` 的写入来模拟"落盘失败"的。如果 C3 让交卷用例直接拿 `databaseForTesting` 开事务，就**绕过了**这个拦截：现有 4 个"写失败可重试"测试会照样通过，但它们测的已经不是新路径。所以本任务的第一步是让用例的写入也走 `AndroidQuizStorage` 的串行写入器，而不是绕开它。

- [ ] **步骤 1：** 给 `AndroidQuizStorage` 加一个通用的事务入口，和现有 `commit`/`commitContent` 一样先 `flush()` 排空合并队列、再在 `worker` 线程上执行：

```kotlin
/** 与 commitContent 同语义：先排空待写快照，再在写入线程上以单事务执行 body。body 抛异常即回滚并返回 false。 */
internal fun <T> transact(body: (QuizDatabase) -> T): Result<T>? {
    if (!flush()) return null
    return runCatching {
        worker.submit<Result<T>> {
            synchronized(this) {
                runCatching { databaseForTesting.transactionWithResult { body(databaseForTesting) } }
            }
        }.get()
    }.getOrElse { Result.failure(it) }
}
```

`Result<T>?` 为 `null` 表示连排队都失败（`flush` 没过）；`Result.failure` 表示事务内抛异常并已回滚。

- [ ] **步骤 2：** `SqlStudyRepository` 在 C2 已接收一个 `transact: (() -> Unit) -> Unit` 参数（默认直接 `database.transaction`）。Android 端把步骤 1 的 `AndroidQuizStorage.transact` 适配成这个形状传进去：`SqlStudyRepository(storage.databaseForTesting) { body -> storage.transact<Unit> { body() } }`。

- [ ] **步骤 3：** `QuizRepository` 初始化用例时传入 `AndroidQuizStorage.open(context)::transact`。这样故障注入、串行化、与旧合并队列的排空关系全部自动继承。

- [ ] **步骤 4：** `StudySessionController.submitExam`（1351–1386 行）中 `persistExamSettlement(...)` 那行改为：

```kotlin
when (val outcome = QuizRepository.submitExamUseCase(record, draftKey = KEY_EXAM_DRAFT)) {
    is SubmitExam.Result.Settled, is SubmitExam.Result.AlreadySettled -> { /* 继续 1380 行后的状态更新 */ }
    SubmitExam.Result.StorageFailure -> { examSubmissionFailed = true; return }
}
```

- [ ] **步骤 5：先写会失败的新测试（停止点 3/3）。** 在 `QuizRepositoryExamPersistenceTest` 追加一个用例，专门验证"交卷后立刻改设置，旧合并队列里的学习快照不会把新记录覆盖掉"：

```kotlin
@Test
fun settingsWriteRightAfterSettlementDoesNotResurrectStaleRecords() {
    repository.importBank(context, "快照覆盖测试", listOf(Question(
        id = "q1", type = QuestionType.SINGLE, question = "题目", answer = listOf("A"),
        options = listOf(Option("A", "甲"), Option("B", "乙"))
    )))
    assertTrue(repository.startExam(1, 1))
    repository.toggleExamAnswer("A", multiple = false)
    repository.submitExam()
    assertTrue(repository.examFinished)
    val settled = repository.studyRecords.single()

    // 交卷成功后立即触发一次旧的延迟写入路径（改设置），它可能携带交卷前的学习快照
    repository.setDarkThemeEnabled(true)
    repository.flushPersistence()

    // 重启：从磁盘重新加载，记录必须还在且内容一致
    repository.resetForTesting()
    repository.init(context)
    assertEquals(listOf(settled), repository.studyRecords)
}
```

跑 `.\gradlew.bat :app:testNativeDebugUnitTest --tests "*QuizRepositoryExamPersistenceTest"`。此时步骤 1–4 已完成，这个新用例**预期通过**。

- 通过：继续步骤 6。
- 失败（记录丢失或被旧快照覆盖）：**停止**。这说明 `flush()` 与 `transact` 之间还有窗口，或者旧 `persist()` 的快照在交卷后又被重新捕获并写回。记录失败的断言和 `AndroidQuizStorage` 的日志，回到步骤 1 修 `transact` 的排空逻辑，不要改测试迁就。

- [ ] **步骤 6：** 跑 `.\gradlew.bat :app:testNativeDebugUnitTest --tests "*QuizRepositoryExam*"`，原有 4 个持久化用例和全部考试用例都必须原样通过。特别确认 `anExamCanBeRetriedAfterOneStorageFailure` 的 `droppedWrites` 仍为 1——这证明故障注入确实打在了新路径上。
- [ ] **步骤 7：提交。** `git commit -m "refactor(android): route exam settlement through use case"`

### 任务 C4：桌面交卷接到用例

**文件：** `compose/study/SharedStudyPage.kt`。

- [ ] **步骤 1：** `settle` 函数（220–253 行）中 `store.settleExam(record)` 改为 `SubmitExam(SqlStudyRepository(database))(record, draftKey = null).let { ... }`，按 `Result` 分支处理。
- [ ] **步骤 2：** 跑 `.\gradlew.bat :composeApp:desktopTest --tests "*StudySessionTest" --tests "*StudyCloseFailureUiTest"`，预期通过。
- [ ] **步骤 3：提交。** `git commit -m "refactor(desktop): route exam settlement through use case"`

---

## 阶段 D：只读查询契约与宿主装配

目标：两端记录详情页通过同一个查询接口读取，页面不再直接持有 `QuizDatabase`。

### 任务 D1：定义并实现 `GetStudyRecord`

**文件：** 新建 `shared/application/.../StudyQueries.kt`；新增 `shared/data/.../SqlStudyQueries.kt`；修改 `LearningState.sq`。

- [ ] **步骤 1：** `LearningState.sq` 追加单条查询：

```sql
selectLearningEntryByRecordId:
SELECT * FROM learning_entry WHERE state_key = ? AND entry_id = ? LIMIT 1;
```

- [ ] **步骤 2：** 定义查询：

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.data.StudyRecord

class GetStudyRecord(private val source: (String) -> StudyRecord?) {
    operator fun invoke(id: String): StudyRecord? = source(id)
}
```

**步骤 3：** `SqlStudyQueries.kt`：

```kotlin
package com.shiti.quiz.data

import com.shiti.quiz.application.GetStudyRecord

class SqlStudyQueries(database: QuizDatabase) {
    val getStudyRecord = GetStudyRecord { id ->
        val row = database.learningStateQueries.selectLearningEntryByRecordId(StudyStateCodec.RECORDS, id).executeAsOneOrNull()
            ?: return@GetStudyRecord null
        StudyStateCodec.recordsFromJson(JSONArray().put(JSONObject(row.payload))).single()
    }
}
```

### 任务 D2：两端记录详情改走查询

**文件：** `app/.../RecordDetailScreen.kt`、`compose/.../records/RecordsWorkspace.kt`、`MainActivity.kt`、`Main.kt`。

- [ ] **步骤 1：** `MainActivity` 的 `ShitiAppShell(importDraft)` 改为 `ShitiAppShell(importDraft, queries = SqlStudyQueries(AndroidQuizStorage.open(this).databaseForTesting))`，`ShitiAppShell` 透传到 `RecordDetailScreen`。
- [ ] **步骤 2：** `RecordDetailScreen`（`:54`）签名加 `queries: SqlStudyQueries`，`:58` 的 `QuizRepository.findStudyRecord(recordId)` 改为 `queries.getStudyRecord(recordId)`。
- [ ] **步骤 3：** 桌面 `RecordsWorkspace`（`:65`）签名加 `queries: SqlStudyQueries`，`App.kt` 调用处传入；详情分支（187–267 行）改用 `queries.getStudyRecord(selectedId)`。
- [ ] **步骤 4：** 跑 `.\gradlew.bat :app:testNativeDebugUnitTest :composeApp:desktopTest`，预期通过。
- [ ] **步骤 5：提交。** `git commit -m "refactor: read study record detail through query contract"`

---

## 阶段 E：收口与退役

目标：删除已被用例完全取代的两个方法，审计未引用代码，构建检查防止回潮。

### 任务 E1：确认无未引用代码

**文件：** 无新增改动；本任务是一次审计。

C0 留下的三个 typealias 是正式再导出，**保留**，与 `WrongEntry` 的现有做法一致。本任务按 R2 扫一遍整轮重构有没有留下没人用的代码。

- [ ] **步骤 1：** 列出本阶段及之前各提交**新增**的公开符号（类、函数、属性）：

```powershell
git diff origin/main...HEAD --unified=0 -- 'apps/android/**/*.kt' |
  Select-String -Pattern '^\+\s*(public |internal )?(class|object|fun|val) (\w+)' |
  ForEach-Object { $_.Matches[0].Groups[3].Value } | Sort-Object -Unique
```

- [ ] **步骤 2：** 对每个符号跑 `rg -n '\b<符号名>\b' apps/android --glob '*.kt'`。只出现在定义处的，就是未引用代码：要么删掉，要么在提交说明里写明保留原因（如被反射或外部回归 runner 使用）。
- [ ] **步骤 3：** 确认 `StudySessionHost.persistExamSettlement`、`QuizRepository.persistExamSettlement` 的引用只剩定义和 `StudySessionController.kt:1371` 这一个调用点，且该调用点已在 C3 改走用例。满足则这两个符号是死代码，按 E2 处理。
- [ ] **步骤 4：** 把审计结果写进提交说明，无代码改动则不产生提交。

### 任务 E2：删除已被用例取代的两个方法

**文件：** `QuizRepository.kt`、`StudySessionHost.kt`。

- [ ] **步骤 1：** `rg -n 'persistExamSettlement' apps/android` 应只剩四处：`StudySessionHost.kt:32` 接口声明、`QuizRepository.kt:517` Host 实现、`QuizRepository.kt:1248` 定义、`StudySessionController.kt:1371` 调用。若 C3 已把 1371 行改走用例，这一处应已消失。
- [ ] **步骤 2：** 删除前三处。`StudySessionHost` 是接口，删方法前确认没有其他实现类（`rg -n ': StudySessionHost' apps/android`）。
- [ ] **步骤 3：** 把 `QuizRepository.banks`、`wrongBook`、`studyRecords` 等五个 `mutableStateListOf` 改为 `private set`，对外只暴露只读 `List`。目前唯一直接写它们的地方是 `QuizRepositoryExamTest.kt:73,135-137` 的 `QuizRepository.banks.clear()` 等四处；而 `QuizRepository.resetForTesting()`（`QuizRepository.kt:1194`）**已经存在**，`QuizRepositoryExamPersistenceTest` 已在用它。所以先把 `QuizRepositoryExamTest` 那四处 `clear()` 改成 `repository.resetForTesting()`（它的 `@Before` 里本来就调了一次，这几处是测试中逓名义上的"再清空"，改为直接调 `resetForTesting()` 语义等价），再收紧可见性。收紧后 `rg -n 'QuizRepository\.(banks|wrongBook|studyRecords|favoriteQuestions|slashedQuestions)\.(clear|add|remove|set)' apps/android` 应无输出。
- [ ] **步骤 4：** 跑全量测试，`QuizRepositoryExamTest`、`QuizRepositoryExamPersistenceTest` 必须原样通过。
- [ ] **步骤 5：提交。** `git commit -m "refactor(android): remove exam settlement superseded by use case"`

### 任务 E3：加依赖边界检查

**文件：** 新建 `scripts/check-boundaries.ps1`；修改 `.github/workflows/android-quality.yml`。

- [ ] **步骤 1：** 新建脚本，断言：
  - `shared/core/build.gradle.kts` 不含 `pdfbox`、`kxml`、`project(":shared:` 
  - `shared/application/build.gradle.kts` 不含 `sqldelight`、`project(":shared:data")`
  - `shared/data/build.gradle.kts` 含 `project(":shared:application")`（实现端口）
  - `apps/android/app/src/native/java/com/shiti/quiz/ui/` 下无 `import com.shiti.quiz.data.QuizDatabase`
  - `apps/android/composeApp/src/jvmAndAndroidMain/` 下无 `import com.shiti.quiz.data.QuizDatabase`（`App.kt` 与 `Main.kt` 除外）
  - 所有 KMP 模块的 `build.gradle.kts` 都应用了 `shiti.kmp.library`，不再各自手写 `androidTarget()` / `jvm("desktop")` / `compileSdk`
  - 模块 `build.gradle.kts` 不含硬编码的第三方坐标（`"group:artifact:version"` 形式），一律走 `libs.xxx`
  - 本次相对 `origin/main` **新增**的 `.kt` 文件不超过 400 行（存量文件不追溯，见任务 0.5）

```powershell
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$script:violations = [System.Collections.Generic.List[string]]::new()
function Assert-NoMatch($relativePath, $pattern, $message) {
    $full = Join-Path $root $relativePath
    if ((Test-Path -LiteralPath $full) -and (Select-String -LiteralPath $full -Pattern $pattern -Quiet)) { $script:violations.Add($message) }
}
function Assert-Match($relativePath, $pattern, $message) {
    $full = Join-Path $root $relativePath
    if (-not (Test-Path -LiteralPath $full) -or -not (Select-String -LiteralPath $full -Pattern $pattern -Quiet)) { $script:violations.Add($message) }
}
# --- 模块依赖方向 ---
Assert-NoMatch 'apps/android/shared/core/build.gradle.kts' 'pdfbox|kxml' 'core 不得依赖文件解析库'
Assert-NoMatch 'apps/android/shared/application/build.gradle.kts' 'sqldelight|shared:data' 'application 不得依赖 data'
Assert-Match 'apps/android/shared/data/build.gradle.kts' 'shared:application' 'data 应实现 application 的端口'

# --- 约定插件与版本目录 ---
$kmpModules = @('shared/core','shared/data','shared/ai','shared/cloud','shared/application','shared/importer','composeApp')
foreach ($module in $kmpModules) {
    $buildFile = "apps/android/$module/build.gradle.kts"
    if (-not (Test-Path -LiteralPath (Join-Path $root $buildFile))) { continue }   # 阶段 A 之前 application/importer 尚不存在
    Assert-Match $buildFile 'shiti\.kmp\.library' "$module 应使用 shiti.kmp.library 约定插件"
    Assert-NoMatch $buildFile 'androidTarget\(\)|jvm\("desktop"\)|compileSdk\s*=' "$module 不应再手写 KMP/Android 公共配置"
    Assert-NoMatch $buildFile '"[a-zA-Z0-9.\-]+:[a-zA-Z0-9.\-]+:[0-9][^"]*"' "$module 含硬编码第三方坐标，请改用 libs.xxx"
}
$allBuildFiles = Get-ChildItem -Recurse -Filter build.gradle.kts (Join-Path $root 'apps/android') -File | Where-Object { $_.FullName -notmatch '\\build\\' }
foreach ($build in $allBuildFiles) {
    Assert-NoMatch $build.FullName '"[a-zA-Z0-9.\-]+:[a-zA-Z0-9.\-]+:[0-9][^"]*"' "$($build.Name) 含硬编码第三方坐标"
}

# --- 页面不得直接持有数据库 ---
$uiFiles = Get-ChildItem -Recurse -Filter *.kt (Join-Path $root 'apps/android/app/src/native/java/com/shiti/quiz/ui')
foreach ($f in $uiFiles) {
    if (Select-String -LiteralPath $f.FullName -Pattern 'import com\.shiti\.quiz\.data\.QuizDatabase' -Quiet) { $script:violations.Add("$($f.FullName) 直接引用 QuizDatabase") }
}

# --- 新增文件体量 ---
$baseRef = if (git -C $root rev-parse --verify --quiet origin/main) { 'origin/main' } else { 'HEAD~1' }
$addedFiles = git -C $root diff --name-only --diff-filter=A "$baseRef...HEAD" -- '*.kt' 2>$null
foreach ($rel in $addedFiles) {
    $full = Join-Path $root $rel
    if ((Test-Path -LiteralPath $full) -and ((Get-Content -LiteralPath $full).Count -gt 400)) { $script:violations.Add("$rel 超过 400 行，请按职责拆分") }
}

if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项边界违规"   # 用 throw 而非 exit，便于 run-local-gates.ps1 捕获并指明是哪道门禁
}
Write-Host '边界检查通过'
```

> 关于硬编码坐标的断言：`kotlin("test")`、`compose.desktop.currentOs` 这类由插件提供的坐标不含版本号，不会被上面的正则命中，不需要豁免。

- [ ] **步骤 2：** 在 CI 的 `shared-and-desktop-tests` job 末尾加一步 `run: pwsh ../../scripts/check-boundaries.ps1`（working-directory 为 `shiti/apps/android`）。
- [ ] **步骤 3：** 本地跑一次，预期输出 `边界检查通过`。
- [ ] **步骤 4：提交。**

---

## 阶段 F：可维护性

目标：半年后回到这个仓库，十分钟内能找到"改交卷逻辑该去哪个文件"，改坏了本地一条命令就能发现。**本阶段不改业务代码。** 放在重构之后，是因为文档要描述的是重构后的结构，提前写会立刻过期。

当前基线（`rg` 核实）：

- 14 个测试文件各自复制了 `JdbcSqliteDriver(IN_MEMORY)` + `Schema.create` + `driver.close()` 这段样板。schema 一变就要改 14 处。
- `docs/universal/架构说明.md` 的"后续迁移顺序"是上一轮 KMP 搭骨架的内容，与本轮不一致，会误导。
- `CONTRIBUTING.md` 的"参与开发"还在讲"Web 相关改动放在 Web 目录"，而 Web 已不是构建目标。
- 没有 PR 模板；提交标题风格混杂（`feat(android):`、`chore: 发布`、无前缀的中文句子）。
- `test/` 下有 6 个子目录，没有一处说明各自的用途和哪些是历史遗留。
- 根目录 15 个 `.log` 和 1 个 `.apk`（已被 `.gitignore` 忽略，仅本地杂乱）。

### 任务 F1：共享测试夹具模块

**文件：** 修改 `shared/data/build.gradle.kts`；新建 `shared/data/src/desktopTestFixtures/kotlin/com/shiti/quiz/data/testing/`；修改 `composeApp/build.gradle.kts`、`desktopApp/build.gradle.kts`。

不新建 Gradle 模块。KMP 的 `testFixtures` 插件只支持 Kotlin/JVM，本项目又关闭了默认层级模板（`kotlin.mpp.applyDefaultHierarchyTemplate=false`），所以自定义源集的依赖解析需要先验证。夹具代码不得放进 `desktopMain`——那会进桌面包。本任务以"自定义源集能否被 `desktopTest` 看见"作为第一个判定式检查点，两条路径都是预定方案。

- [ ] **步骤 1：先验证自定义源集可用。** 在 `shared/data/build.gradle.kts` 的 `kotlin { sourceSets { … } }` 内追加：

```kotlin
val desktopTestFixtures by creating {
    dependsOn(getByName("desktopMain"))
    kotlin.srcDir("src/desktopTestFixtures/kotlin")
    dependencies { implementation(libs.sqldelight.sqlite.driver) }
}
getByName("desktopTest") { dependsOn(desktopTestFixtures) }
```

在 `src/desktopTestFixtures/kotlin/com/shiti/quiz/data/testing/` 放一个 `object FixtureProbe`，在 `SettingsStoreTest` 里加一行 `FixtureProbe` 引用，跑 `.\gradlew.bat :shared:data:desktopTest --tests "*SettingsStoreTest"`。这是一个**判定式检查点**，两条路都是预定方案：

| 结果 | 动作 |
| --- | --- |
| 通过 | 删掉 `FixtureProbe`，继续步骤 2（夹具放在 `desktopTestFixtures` 源集）。 |
| 报源集依赖错误或 `FixtureProbe` 未解析 | 回退本步骤对 `build.gradle.kts` 的改动。新建独立模块 `:shared:test-fixtures`（`shiti.kmp.library` 插件，一个 build 文件、三个源文件），`:shared:data`、`:composeApp`、`:desktopApp` 的 `desktopTest` 依赖它。后续步骤相同，只是路径前缀从 `shared/data/src/desktopTestFixtures/` 换成 `shared/test-fixtures/src/jvmAndAndroidMain/`。 |

独立模块方案不依赖源集层级，在当前配置下没有已知的失败模式。若它也编译不过（停止点 2/3），**停止**并记录完整报错——这说明阶段 0 的约定插件在测试配置上有缺陷，需要先修 0.2。

- [ ] **步骤 2：** 新建 `testing/TestDatabase.kt`：

```kotlin
package com.shiti.quiz.data.testing

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore
import java.io.File

/** 每次调用建一个全新的内存库并建好 schema；关闭即丢弃。 */
fun withDatabase(block: (context: TestDatabase) -> Unit) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)))
    } finally {
        driver.close()
    }
}

/** 需要落盘文件（备份、图片、迁移）的测试用这个，目录在 block 结束后删除。 */
fun withDatabaseDirectory(block: (context: TestDatabase, directory: File) -> Unit) {
    val directory = createTempDir(prefix = "shiti-test-")
    val driver = JdbcSqliteDriver("jdbc:sqlite:${File(directory, "quiz.sqlite").absolutePath}")
    try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)), directory)
    } finally {
        driver.close()
        directory.deleteRecursively()
    }
}

class TestDatabase(val database: QuizDatabase) {
    val catalog: QuestionBankStore get() = QuestionBankStore(database)
    val study: StudyStore get() = StudyStore(database)
}
```

- [ ] **步骤 3：** 新建 `testing/TestQuestions.kt`，把各测试里反复出现的最小题目构造集中起来：

```kotlin
package com.shiti.quiz.data.testing

import com.shiti.quiz.core.study.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

fun singleChoice(id: String, text: String = "题干", answer: String = "A", optionCount: Int = 4): Question =
    Question(
        id = id, type = QuestionType.SINGLE, question = text, answer = listOf(answer),
        options = (0 until optionCount).map { i ->
            com.shiti.quiz.importer.model.Option(key = ('A' + i).toString(), text = "选项${'A' + i}")
        }
    )

fun ref(bankId: String = "bank", bankName: String = "题库", question: Question): StudyQuestionRef =
    StudyQuestionRef(bankId, bankName, question = question)
```

- [ ] **步骤 4：** 跑 `.\gradlew.bat :shared:data:desktopTest`，确认现有测试不受影响。
- [ ] **步骤 5：提交。** `git commit -m "test(data): share in-memory database fixture via testFixtures"`

### 任务 F2：迁移 14 个测试文件到共享夹具

**文件：** `shared/data/src/desktopTest/` 下 11 个测试类；`composeApp/src/desktopTest/.../study/StudySessionTest.kt`、`StudyCloseFailureUiTest.kt`、`DesktopReadBenchmark.kt`。

- [ ] **步骤 1：** 先迁一个最简单的 `SettingsStoreTest.kt`：删掉类内的 `withStore`，改 `import com.shiti.quiz.data.testing.withDatabase`，调用处 `withDatabase { ctx -> ctx.study … }`。跑它，通过。
- [ ] **步骤 2：** 其余 13 个按同样方式迁移。**只改测试的装配代码，不改任何断言**。涉及落盘文件的（`BackupCodecTest`、`BackupCancellationTest`、`QuizDatabaseTransactionTest`）用 `withDatabaseDirectory`。
- [ ] **步骤 3：** 迁完后 `rg -n 'JdbcSqliteDriver\(JdbcSqliteDriver\.IN_MEMORY\)' apps/android --glob '*.kt'` 应只剩 `testing/TestDatabase.kt` 一处。
- [ ] **步骤 4：R4 核对。** `git diff --stat origin/main -- '**/*Test*.kt'` 的测试文件数不变；每个测试类的 `@Test` 数量与迁移前一致（可用 `rg -c '@Test'` 逐文件对比）。
- [ ] **步骤 5：** 跑全量测试。
- [ ] **步骤 6：提交。** `git commit -m "test: migrate 14 test files to shared fixture"`

> `DesktopReadBenchmark.kt` 是基准而非单元测试，同样迁过去，保证它与真实测试用同一套建库方式。

### 任务 F3：维护手册与架构文档刷新

**文件：** 新建 `docs/universal/维护手册.md`；修改 `docs/universal/架构说明.md`。

- [ ] **步骤 1：** 新建 `维护手册.md`，固定六节，每节不超过一屏：

```markdown
# 拾题维护手册

### 改一个功能，去哪个文件

| 我要改… | 去这里 | 先跑哪个测试 |
| --- | --- | --- |
| 判题规则、错题掌握条件 | `shared/core/.../core/study/` | `:shared:core:desktopTest --tests *AnswerEvaluatorTest` |
| 题库读写、学习记录、备份编解码 | `shared/data/.../data/` | `:shared:data:desktopTest` |
| 文件格式解析（DOCX/XLSX/PDF/TXT） | `shared/importer/` | 外部解析器回归 |
| 一个业务动作怎么做（交卷、导入确认） | `shared/application/` | `:shared:application:desktopTest` |
| 桌面某个页面 | `composeApp/.../compose/<页面>/` | `:composeApp:desktopTest --tests *<页面>*` |
| Android 某个页面 | `app/src/native/.../ui/screens/` | `:app:testNativeDebugUnitTest --tests *<页面>*` |
| 数据库表或索引 | `shared/data/.../sqldelight/` | 见下方"改数据库" |
| 构建配置、依赖版本 | `gradle/libs.versions.toml`、`buildLogic/` | `scripts/check-boundaries.ps1` |

### 改数据库

1. 改 `.sq` 文件里的表或索引定义。
2. 新建 `<n>.sqm`，手写对应的 `CREATE`/`ALTER`。SQLite 删索引、删列没有 down migration。
3. 跑 `.\gradlew.bat :shared:data:generateSqlDelightInterface :shared:data:verifyCommonMainQuizDatabaseMigration`。顺序不能反。
4. 用真实库副本跑一遍迁移，确认旧数据可读。

**不要动 `sqldelight/databases/1.db`。** 它是 v1 基线快照，校验任务从它出发依次应用所有 `.sqm`。加迁移不需要、也不应该提交新的 `.db`。

加唯一索引前，先在真实库副本上 `SELECT … HAVING COUNT(*) > 1` 审计重复。

### 新增一个 KMP 模块

`build.gradle.kts` 写 `plugins { id("shiti.kmp.library") }`，只声明自己的依赖，不要手写 `androidTarget()`/`compileSdk`。模块只能依赖比自己更底层的模块，方向见 `架构说明.md`。

### 新增一个业务动作

1. 规则是纯计算 → 放 `:shared:core`，先写无数据库的测试。
2. 需要读写 → 在 `:shared:application` 定义用例和端口，在 `:shared:data` 实现。
3. 两端页面只调用用例。Android 侧的旧 `QuizRepository.persist()` 路径在收口完成前仍存在，新动作不要走它。

### 提交前

`scripts/run-local-gates.ps1`。Windows 上若 Robolectric 报 `MAX_PATH`，把 `TMP`/`TEMP` 设到短路径。

### 发布

见 `Git-Release-操作速查.md`。版本号同时改 `app/build.gradle.kts` 的 `versionCode`/`versionName` 和 `desktopApp/build.gradle.kts` 的 `packageVersion`。
```

手册里引用的路径是阶段 E 结束后的结构。阶段 A–E 进行期间，这张表可能与现状有出入，这是预期的；手册在 F3 时点落地。

- [ ] **步骤 2：** `架构说明.md`：模块表追加 `:shared:application` 与 `:shared:importer` 两行；"依赖方向"一节加 `core ← application ← data ← {composeApp, app}` 与 `data → application`（实现端口）这两条边；**删除**"后续迁移顺序"整节，替换为一行指向本方案和 `维护手册.md`。
- [ ] **步骤 3：** 校验手册里的路径都存在：

```powershell
$doc = Get-Content -Raw -Encoding utf8 docs/universal/维护手册.md
$paths = [regex]::Matches($doc, '`((?:shared|composeApp|app|gradle|buildLogic|scripts|docs)/[^`\s]+)`') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique
$missing = $paths | Where-Object { -not (Test-Path "apps/android/$_") -and -not (Test-Path $_) }
if ($missing) { $missing; exit 1 } else { "手册路径 $($paths.Count) 个，全部存在" }
```

- [ ] **步骤 4：提交。** `git commit -m "docs: add maintenance handbook and refresh architecture doc"`

### 任务 F4：贡献指南与文档索引

**文件：** `CONTRIBUTING.md`、`docs/README.md`。

- [ ] **步骤 1：** `CONTRIBUTING.md` 的"参与开发"一节整体替换：

```markdown
### 参与开发

开始前先读 `docs/universal/维护手册.md`，里面有"改一个功能去哪个文件"的对照表。

- 改动范围保持清晰，一个 PR 只做一件事。
- 涉及题库导入解析时，在 `test/native-parser-regression/samples/` 补样例并跑回归。
- 涉及数据库时，按手册"改数据库"五步走，不要直接改 `.db`。
- 不删除、不隐藏现有功能；不提交个人信息、专有题库、密钥、缓存文件或构建产物。
- 提交标题用 `类型(范围): 说明`，类型取 `feat|fix|refactor|test|docs|build|ci|chore|release`。

历史 Web 代码保留在 `apps/web/` 供旧数据格式参考，不再是构建目标。
```

- [ ] **步骤 2：** `docs/README.md` 的"工程与发布"一节追加三条：`维护手册`、`架构说明`旁标注日期、`拾题底层架构重构方案` 与 `拾题交互重构指南`。"计划归档参考"一节追加 `docs/superpowers/plans/2026-11-27-shiti-refactor-final-plan.md`，并注明它是当前执行中的计划。
- [ ] **步骤 3：** 跑 `docs` 的链接检查：

```powershell
$broken = Get-ChildItem -Recurse -Filter *.md docs, CONTRIBUTING.md, README.md | ForEach-Object {
    $file = $_
    [regex]::Matches((Get-Content -Raw -Encoding utf8 $file.FullName), '\]\(([^)#]+?)(?:#[^)]*)?\)') |
        ForEach-Object { $rel = $_.Groups[1].Value; if ($rel -notmatch '^(https?:|mailto:)' -and -not (Test-Path -LiteralPath (Join-Path $file.DirectoryName $rel))) { "$($file.Name) -> $rel" } }
}
if ($broken) { $broken; exit 1 } else { '文档链接全部可达' }
```

- [ ] **步骤 4：提交。** `git commit -m "docs: update contributing and docs index"`

### 任务 F5：PR 模板与提交说明校验

**文件：** 新建 `.github/pull_request_template.md`、`scripts/check-pr.ps1`；修改 `.github/workflows/android-quality.yml`。

- [ ] **步骤 1：** 新建 PR 模板。它把"功能保全规则"带进每一个 PR：

```markdown
<!-- 标题格式：类型(范围): 说明。类型取 feat|fix|refactor|test|docs|build|ci|chore|release -->

### 改了什么

<!-- 一两句话。重构请写明"从哪里搬到哪里"。 -->

### 为什么

<!-- 关联的 issue、诊断报告编号或本方案里的任务号。 -->

### 功能保全

- [ ] 没有删除、隐藏或禁用现有功能
- [ ] 旧入口移走时，新入口已接通（入口对照表见本方案 B2 步骤 10）
- [ ] 没有留下未被引用的代码
- [ ] 改了枚举名 / 持久化键 / JSON 字段时，加了旧格式的解码兼容和测试

### 测试

- [ ] 测试文件数未减少；删除的测试已在同提交补上等价的
- [ ] 本地跑过 `scripts/run-local-gates.ps1`

<!-- 手动验证写了什么：设备、步骤、结果 -->
```

- [ ] **步骤 2：** 新建 `scripts/check-pr.ps1`，在 CI 里对 PR 的标题与改动做机械校验：

```powershell
param([string]$Title = $env:PR_TITLE, [string]$BaseRef = 'origin/main')
$ErrorActionPreference = 'Stop'
$script:violations = [System.Collections.Generic.List[string]]::new()
$root = Split-Path -Parent $PSScriptRoot

if ($Title -and $Title -notmatch '^(feat|fix|refactor|test|docs|build|ci|chore|release)(\([\w.\-]+\))?!?: .+') {
    $script:violations.Add("PR 标题不符合约定：'$Title'")
}

# 禁止提交的文件类型
$forbidden = git -C $root diff --name-only --diff-filter=A "$BaseRef...HEAD" |
    Where-Object { $_ -match '\.(apk|exe|msi|db|sqlite|jks|keystore|p12|pem|key)$' -or $_ -match '(^|/)(secrets|credentials)[^/]*\.(json|properties|txt|xml)$' }
foreach ($file in $forbidden) { $script:violations.Add("不应提交的文件：$file") }

# 二进制数据库只允许出现在 sqldelight/databases/ 下
$dbElsewhere = git -C $root diff --name-only --diff-filter=A "$BaseRef...HEAD" |
    Where-Object { $_ -match '\.db$' -and $_ -notmatch 'sqldelight/databases/' }
foreach ($file in $dbElsewhere) { $script:violations.Add("数据库文件只能放在 sqldelight/databases/：$file") }

if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项违规"   # throw 而非 exit：让 run-local-gates.ps1 能捕获并指明门禁
}
Write-Host 'PR 检查通过'
```

> `.db` 的豁免路径只覆盖现有的 `1.db` 基线快照。任务 A3 不新增 `.db`；用户真实库、导出文件都被拦在外面。

- [ ] **步骤 3：** CI 新增一个 `pr-hygiene` job，只在 `pull_request` 事件运行，把 `${{ github.event.pull_request.title }}` 传给 `PR_TITLE`：

```yaml
  pr-hygiene:
    if: github.event_name == 'pull_request'
    runs-on: windows-latest
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@v4
        with: { path: shiti, fetch-depth: 0 }
      - name: Check PR title and forbidden files
        shell: pwsh
        working-directory: shiti
        run: ./scripts/check-pr.ps1 -Title "${{ github.event.pull_request.title }}"
```

- [ ] **步骤 4：** 开一个标题写成随便一句话的测试 PR，确认 job 失败；改成 `test: verify pr title check` 后确认通过，然后关掉。
- [ ] **步骤 5：提交。** `git commit -m "ci: add pull request template and commit message check"`

### 任务 F6：夹具清单与完整性校验

**文件：** 新建 `test/fixtures/README.md`、`scripts/verify-fixtures.ps1`。

- [ ] **步骤 1：** `test/fixtures/README.md`，逐目录说明：

```markdown
# 测试目录说明

| 目录 | 用途 | 是否在 CI 运行 |
| --- | --- | --- |
| `native-parser-regression/` | 外部解析器回归：`samples/` 输入、`expected/` 期望、`runner/` 独立 Gradle 工程、`tools/compare_regression.py` 比对 | 是，73 例 |
| `android-katex/` | KaTeX 公式渲染的离线资源与用例 | 是，`LatexComparisonBankTest` |
| `web-session/`、`web-webdav/`、`web-ai-practice/` | **历史 Web 版**的会话、WebDAV、AI 练习测试 | 否。仅作旧 JSON/ZIP 格式参考 |
| `fixtures/` | 跨模块共用的测试素材（题库样本、带图 ZIP、旧格式备份） | 被上面各目录引用 |

新增共用的题库样本放 `fixtures/`，不要放进某个模块的测试资源目录。

专有题库、含个人信息的文件、真实密钥**不得**进入本目录。
```

- [ ] **步骤 2：** `scripts/verify-fixtures.ps1`。配对规则是**按编号**而非按文件名主干：`expected/` 下每个 `NN_名称.json` 是一个用例；`samples/` 下同编号 `NN_` 的文件是它的输入，**单文件用例 1 个、题目+答案双文件用例 2 个**（如 `05_dual_questions.txt` + `05_dual_answers.txt` 对应 `05_dual.json`）。现状：73 个用例、84 个样本文件、11 组双文件。

```powershell
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$reg = Join-Path $root 'test/native-parser-regression'
$script:violations = [System.Collections.Generic.List[string]]::new()

$sampleFiles = Get-ChildItem -File (Join-Path $reg 'samples')
$expectedFiles = Get-ChildItem -File (Join-Path $reg 'expected') -Filter *.json

# 编号 = 文件名开头两位数字
$sampleByCase = @{}   # 用例编号 -> [string[]] 样本文件名
foreach ($file in $sampleFiles) {
    if ($file.Name -notmatch '^(\d{2})_') { $script:violations.Add("样本文件名缺少 NN_ 前缀：$($file.Name)"); continue }
    $case = $Matches[1]
    $list = [System.Collections.Generic.List[string]]::new()
    if ($sampleByCase.ContainsKey($case)) { $list.AddRange([string[]]$sampleByCase[$case]) }
    $list.Add($file.Name)
    $sampleByCase[$case] = $list.ToArray()
}
$expectedByCase = @{}
foreach ($file in $expectedFiles) {
    if ($file.Name -notmatch '^(\d{2})_') { $script:violations.Add("期望文件名缺少 NN_ 前缀：$($file.Name)"); continue }
    $case = $Matches[1]
    if ($expectedByCase.ContainsKey($case)) { $script:violations.Add("编号 $case 在 expected 下有多个文件：$($expectedByCase[$case]), $($file.Name)") }
    $expectedByCase[$case] = $file.Name
}

foreach ($case in $expectedByCase.Keys) {
    if (-not $sampleByCase.ContainsKey($case)) { $script:violations.Add("用例 $case（$($expectedByCase[$case])）没有任何样本文件") }
}
foreach ($case in $sampleByCase.Keys) {
    if (-not $expectedByCase.ContainsKey($case)) { $script:violations.Add("样本 $($sampleByCase[$case] -join ', ') 没有对应的 expected 文件") }
    elseif ($sampleByCase[$case].Count -gt 2) { $script:violations.Add("用例 $case 有 $($sampleByCase[$case].Count) 个样本文件，最多 2 个（题目 + 答案）") }
}
foreach ($file in (Get-ChildItem -Recurse -File (Join-Path $root 'test/fixtures'))) {
    if ($file.Length -eq 0) { $script:violations.Add("空文件：$($file.FullName)") }
    if ($file.Length -gt 20MB) { $script:violations.Add("超过 20 MB：$($file.FullName)") }
}
if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项违规"   # throw 而非 exit：让 run-local-gates.ps1 能捕获并指明门禁
}
Write-Host "夹具检查通过（用例 $($expectedByCase.Count) 个，样本文件 $($sampleFiles.Count) 个）"
```

> 这段脚本在编写时已对当前套件实测：按编号配对后 73 个用例全部有样本，11 组双文件用例各 2 个样本，无孤儿文件。

- [ ] **步骤 3：** 把这一步加进 CI 的 `shared-and-desktop-tests` job，紧跟外部解析器回归之后。
- [ ] **步骤 4：** 本地跑一遍，预期输出 `夹具检查通过（用例 73 个，样本文件 84 个）`。
- [ ] **步骤 5：提交。** `git commit -m "test: add fixture manifest and integrity check"`

### 任务 F7：本地门禁一键脚本

**文件：** 新建 `scripts/run-local-gates.ps1`。

- [ ] **步骤 1：** 把散落在各阶段的验证命令收进一个脚本，按"快失败在前"排序：

```powershell
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Invoke-Gate([string]$Name, [scriptblock]$Body) {
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    try {
        & $Body
        # 只有原生命令（gradlew.bat、git）才设置 $LASTEXITCODE；.ps1 子脚本统一用 throw 报错
        if ($LASTEXITCODE -ne 0) { throw "退出码 $LASTEXITCODE" }
    } catch {
        Write-Host "门禁失败：$Name —— $_" -ForegroundColor Red
        exit 1
    }
}

Push-Location (Join-Path $root 'apps/android')
try {
    $gradle = Join-Path $root 'apps/android/gradlew.bat'
    Invoke-Gate '脚本可解析' { & $gradle help --offline --quiet }
    Invoke-Gate '共享模块单测' { & $gradle :shared:application:desktopTest :shared:importer:desktopTest :shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest --quiet }
    Invoke-Gate '数据库迁移校验' { & $gradle :shared:data:verifyCommonMainQuizDatabaseMigration --quiet }
    Invoke-Gate 'Compose 与桌面' { & $gradle :composeApp:desktopTest :desktopApp:test --quiet }
    Invoke-Gate 'Android 单测' { & $gradle :app:testNativeDebugUnitTest --quiet }
} finally { Pop-Location }

Invoke-Gate '外部解析器回归' { & (Join-Path $root 'test/native-parser-regression/run-external-regression.ps1') }
Invoke-Gate '夹具完整性' { & (Join-Path $root 'scripts/verify-fixtures.ps1') }
Invoke-Gate '依赖边界与文件体量' { & (Join-Path $root 'scripts/check-boundaries.ps1') }
Invoke-Gate 'PR 文件卫生' { & (Join-Path $root 'scripts/check-pr.ps1') }
Invoke-Gate '空白与行尾' { git -C $root -c core.safecrlf=false diff --check }

Write-Host "`n全部门禁通过" -ForegroundColor Green
```

> 这套脚本约定：**被调用的 `.ps1` 发现问题时用 `throw`，不用 `exit 1`**。原因是在同一进程里用 `& script.ps1` 调用时，子脚本的 `exit` 会直接结束整个调用方，外层的 `try/catch` 根本接不到；而 `throw` 会变成可捕获的异常，让 `Invoke-Gate` 打印出是哪一道门禁失败。在 CI 里单独运行某个脚本时，`throw` 同样让 `pwsh -File` 以非零退出码结束，不影响流水线。任务 E3、F5、F6 里给出的脚本尾部 `if ($violations.Count) { …; exit 1 }` 请相应改为：

```powershell
if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项边界违规"
}
```

- [ ] **步骤 2：** 在 `README.md` 的"使用说明"前加一小节"本地开发"：三条命令（`scripts/run-local-gates.ps1`、`apps/android/gradlew.bat :app:assembleNativeDebug`、`:desktopApp:run`）和一句指向维护手册的话。
- [ ] **步骤 3：** 从干净工作区跑一遍 `scripts/run-local-gates.ps1`，预期最后输出 `全部门禁通过`。记录总耗时写进维护手册"提交前"一节，让后来者知道要等多久。
- [ ] **步骤 4：提交。** `git commit -m "build: add single local gates script"`

---

## 验证矩阵

每个阶段结束跑对应列。全量命令在最后一行。

| 阶段 | 主机测试 | 构建 | 真机 / 手动 |
| --- | --- | --- | --- |
| 0 | `:shared:data:desktopTest`（0.1、0.2 每迁一个模块各跑一次） | `:app:assembleNativeDebug`，产物哈希与改动前一致 | 无 |
| A | `:shared:core:desktopTest`、`:shared:data:desktopTest`、外部解析器回归 | `:app:compileNativeDebugKotlin` | 无 |
| B | `:app:testNativeDebugUnitTest`、`:composeApp:desktopTest` | `:app:assembleNativeDebug`、`:desktopApp:jar` | Android：四 tab 切换、直接开始、刷完继续；桌面：同左 |
| C | C0 后：`:shared:data:desktopTest :composeApp:desktopTest :app:compileNativeDebugKotlin`；C2–C4 后：`:shared:data:desktopTest`、`:app:testNativeDebugUnitTest --tests *ExamPersistenceTest`、`:composeApp:desktopTest --tests *StudySessionTest --tests *StudyCloseFailureUiTest` | 同上 | 双端交卷、断网重试、连点；交卷后立刻改设置再重启，记录仍在 |
| D | `:app:testNativeDebugUnitTest`、`:composeApp:desktopTest` | 同上 | 双端打开历史记录 |
| E | 全量 | 全量 + 安装包 | 跨端备份往返 |
| F | 全量（测试数不减，见 R4） | 全量 | 按 `维护手册.md` 的"新人上手指引"从零走一遍，不卡壳 |

**全量命令：**

```powershell
cd apps\android
.\gradlew.bat help --offline
.\gradlew.bat :shared:application:desktopTest :shared:importer:desktopTest :shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest :composeApp:desktopTest :desktopApp:test :app:testNativeDebugUnitTest :app:assembleNativeDebug
..\..\test\native-parser-regression\run-external-regression.ps1
..\..\scripts\check-boundaries.ps1
git diff --check origin/main...HEAD
```

> Windows 上 Robolectric 对 `TMP` 路径长度敏感。若 `testNativeDebugUnitTest` 报 `MAX_PATH`，把 `TMP`/`TEMP` 设到短路径（如 `X:\tmp`）后重跑。

**功能保全核对（每个阶段结束时填一遍）：**

| 阶段 | 必须原样保留的功能 | 证据 |
| --- | --- | --- |
| 0 | 全部。本阶段不动业务代码 | Debug APK 哈希与改动前一致；测试文件数不变 |
| A | 全部。只拆模块、加索引 | 外部解析器回归 73/73；`:shared:data` 12 个测试类全过 |
| B | 练习设置全部选项（含自选题号、题型筛选、批量组大小）、考试、背题、斩题、笔迹、快速编辑、AI 入口、导入、文档识别、错题本、收藏、记录、WebDAV、数据管理 | 新增「直接开始」是加法；B2 步骤 10 的入口对照表逐项打勾；`RouteSnapshotCompatibilityTest` 通过 |
| C | 考试结算、超时自动交卷、重试、草稿恢复 | `QuizRepositoryExamPersistenceTest` 4 个用例、`StudyCloseFailureUiTest` 原样通过 |
| D | 记录详情、仅看错题、重练错题、删除记录 | 两端打开同一条旧记录，字段一致 |
| E | 全部 | 全量矩阵；`QuizRepositoryExamTest` 原样通过（它直接 `clear()` 集合） |

---

## 风险与范围外事项

### 本方案内的风险

| 风险 | 应对 |
| --- | --- |
| `release/` 下 8 个历史发行 APK 被 git 跟踪，与 `.gitignore` 规则矛盾 | 前置条件 P6 由负责人决定，单独提交。F5 的 `check-pr.ps1` 只拦**新增**的 `.apk`，不误伤这 8 个。 |
| 重构中功能入口被顺手移走或隐藏 | 全阶段遵守功能保全规则 R1–R4；评审先看 B2 的入口对照表。 |
| Android `MainTab` 枚举改名后旧路由快照解码失败 | B2 用旧字面量写测试并加 `legacyTabNames` 映射；今后改任何枚举名照此办理。 |
| 约定插件把 `compileSdk`/`minSdk`/`jvmTarget` 收到一处，升版本一次影响所有模块 | 这正是目的。在 toml 改一个数字后跑全量矩阵；CI 已监听 `*.toml`。 |
| `includeBuild("buildLogic")` 与关闭的默认层级模板同时存在，可能出现源集告警 | 约定插件手写了三条 `dependsOn` 边，与现状一致。出现新告警时用 `:shared:data:kotlinSourceSets` 对照迁移前输出定位。 |
| Actions `paths` 的基准可能是仓库根而非工作目录 | 0.4 步骤 2 用空 PR 实测；两次都不触发则记录，不阻塞后续。 |
| "硬编码坐标"正则误伤合法写法 | 正则要求冒号后紧跟数字版本号，`kotlin("test")` 不会命中。出现误伤加 `-notmatch` 豁免清单，不放宽正则。 |
| A3 的唯一索引在历史库上失败 | 停止点 1：先审计，有重复则设计去重迁移。A3 位于阶段 A、先于一切功能改动，保证在用户拿到新版本前完成。 |
| 旧合并队列的学习快照覆盖新交卷记录 | C3 让用例走 `AndroidQuizStorage.transact`，继承排空与串行；步骤 5 的停止点测试专门验证"交卷后立刻改设置再重启"。 |
| 故障注入 `OneFailedWriteContext` 被新路径绕过，导致"重试"测试空转 | C3 让写入经 `AndroidQuizStorage`，C3 步骤 6 要求 `droppedWrites` 仍为 1 作为证据。 |
| 桌面 `SharedStudyPage.sources` 仍全量加载所有题目 | 性能议题，不在本方案范围。 |

### 范围外事项

以下事项明确**不在**本方案 30 个任务内，记录于此以免遗失。

| 事项 | 说明 |
| --- | --- |
| 按讲义原题号选范围 | 交互指南中的功能，依赖 `ChapterScopeParser` 的章节识别率。需先在真实题库上验证识别率，B 阶段稳定后另立任务。 |
| 学生可用性测试 | 交互指南文末 8 个任务目前是目标值。B 阶段完成后找 3–5 名学生实测，再定默认值（如「直接开始」是否优先未练题）。 |
| Windows 安装包验收 | MSI/EXE 的安装、卸载、升级在真实 Windows 上的验收，沿用现有发布流程。 |
| 桌面首页按需加载 | `sources` 全量加载属性能优化，见上。 |
| 工具链升级 | Kotlin 1.9.24 + AGP 8.5.2 的兼容告警、Gradle 9 弃用 API。阶段 0 只搬位置不升级；升级另立任务。 |

---


## 提交顺序一览

```text
0.1  build: adopt version catalog
0.2  build: add KMP library convention plugin
0.3  chore: add editorconfig and dependabot
0.4  ci: watch build logic and scripts
A1  feat(build): add :shared:application module skeleton
A2  refactor(core): move file parsing into :shared:importer
A3  feat(data): unique index on learning_entry.entry_id
B1  feat(core): add cycling random practice queue
B2  refactor(android): four-tab navigation
B3  refactor(desktop): four-section navigation
B4  feat: unlimited random practice (android + desktop)
B5  feat(desktop): resume last sequential practice
C0  refactor(core): move study record models into shared core
C1  feat(application): define SubmitExam use case and port
C2  feat(data): settle exam with draft in one transaction
C3  refactor(android): route exam settlement through use case
C4  refactor(desktop): route exam settlement through use case
D1  feat(data): single-record query by id
D2  refactor: read study record detail through query contract
E2  refactor(android): remove exam settlement superseded by use case
E3  ci: add dependency boundary check
F1  test(data): share in-memory database fixture via testFixtures
F2  test: migrate 14 test files to shared fixture
F3  docs: add maintenance handbook and refresh architecture doc
F4  docs: update contributing and docs index
F5  ci: add pull request template and commit message check
F6  test: add fixture manifest and integrity check
F7  build: add single local gates script
```

提交列表里没有 `0.5` 和 `E1`：前者是拆分规则，落实在后续各阶段的文件拆分与 E3 的行数断言里；后者是一次审计，无代码改动时不产生提交。
