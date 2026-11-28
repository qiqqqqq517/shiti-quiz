# 拾题架构与交互重构最终实施方案

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

| | |
| --- | --- |
| **版本** | 最终实施方案 · 2026-11-27（完成可执行性复核） |
| **基线** | 代码核查起点为 `main@2728e78` 加当前未提交续修；正式实施基线以 P4 固定的提交 SHA 与源码清单为准 |
| **设计依据** | [底层架构重构方案](../../拾题底层架构重构方案.md) · [交互重构指南](../../拾题交互重构指南.md) |
| **目标** | 以双端交卷为首个共享应用层写入闭环；落地「刷题｜题库｜复习｜我的」四组导航与不限题数的「直接开始」随机练习，保全其他现有功能 |
| **范围** | 7 个阶段（0、A–F），30 个任务，其中 28 项产出提交。阶段 F 补齐测试、构建门禁与维护文档，不改产品业务行为 |
| **技术栈** | Kotlin 1.9.24 · KMP（`jvmAndAndroidMain` 中间源集）· Compose · SQLDelight 2.0.2 · AGP 8.5.2 · JUnit 4 + kotlin-test |

**执行方式。** 按阶段顺序推进，有产出的任务各形成一个可独立审阅的提交；0.5 与 E1 不单独提交，B4 的 Android/桌面改动作为同一项任务验收后提交。任务内按编号执行，标为“先写失败测试”的步骤先记录失败，再实现并复验。提交只在执行者已获得相应授权时进行，按精确文件清单暂存，不使用 `git add .`、`git add -A` 或目录暂存。源码撤销与数据降级分别验收，不能把 `git revert` 当作数据库回退。文中原有行号只用于定位，动手前用 `rg` 重新核查。

**当前状态。** 本文件定稿不代表 30 项任务已经完成；所有任务保持未勾选。2026-11-27 本次复核只修改方案文档，未执行本方案的产品重构、提交、推送、PR、发布或用户库迁移。后文代码是拟实施内容；当前源码事实、未来目标和验收结果分别记录，未运行的命令不得填为通过。

**两种检查点。** 文中的检查点分两类，执行时不要混：

- **判定式**（写作"若…则…"）：结果取决于当时环境，两条路都是预定方案，按判定条件选一条，不需要再决策。
- **停止式**（写作“停止点”）：A3 历史重复 ID 尚无无损处置方案、F1 三个测试消费者任一不可见或夹具泄入主包、C3 旧快照/故障原子性回归不通过。条件未满足时不得推进依赖该结果的任务；其他可以独立完成的文档核查照常推进。


## 功能保全规则（全阶段适用）

**重构不删除、不隐藏、不禁用任何现有功能。** 每个任务都必须同时满足下面四条，否则不得提交。

| 规则 | 怎么证明 |
| --- | --- |
| **R1 功能入口不丢** | 旧入口被移走前，新入口必须已经接通。提交说明里写"X 从 A 移到 B，入口 N 个→N 个"。底栏/侧栏项数变化时，逐项列出每个旧项的新去处。 |
| **R2 不留死代码** | 搬迁后用引用清单、编译与测试确认消费者已迁移，再删旧实现；不要留无人使用的 `@Deprecated` 或占位类。新引入的过渡 `typealias` 同任务移除；已有兼容导出只有在列明消费者与兼容测试后才可保留。C0 新迁类型统一改引用，不新增别名。 |
| **R3 存量数据与状态可读** | 枚举名、持久化键、JSON 字段、SQLite 列名被用户库或 `rememberSaveable` 引用时，改名必须带解码兼容分支，并用旧格式的字面量写测试。 |
| **R4 测试不减** | 按测试行为核对，迁文件或减少重复夹具代码不等于减少测试。现有断言只允许等价迁移或更新等价文案；删除一个测试必须在同任务补上同一行为的覆盖，并列旧→新对应。记录执行总数、通过、失败、错误、跳过，不能用净行数证明覆盖率。 |

**不满足则不放行。** 每个任务提交前，以 P4 固定基线检查已提交、暂存、未暂存和未跟踪源码。以下命令从仓库根执行；E3 之后由共享 Git 工具收集完整文件范围：

```powershell
$base = (Get-Content -LiteralPath '.reports/drafts/refactor-baseline/baseline-sha.txt' -Raw).Trim()
if ($base -notmatch '^[0-9a-f]{40,64}$') { throw '缺少已验固定基线 SHA' }
# R2：声明清单只是审计辅助，另核对扩展函数、data class、反射与外部 runner。
$diff = @(& git -c core.quotepath=false diff --unified=0 $base -- 'apps/android/**/*.kt')
if ($LASTEXITCODE -ne 0) { throw '读取工作树差异失败' }
$removed = $diff |
    Select-String -Pattern '^-\s*(public |internal )?(class|object|fun|val|var) (\w+)' |
    ForEach-Object { $_.Matches[0].Groups[3].Value } | Sort-Object -Unique
foreach ($name in $removed) {
    $hits = rg -n "\b$name\b" apps/android test --glob '*.kt'
    if ($hits) { "仍有引用：$name"; $hits }
}
# R4：查看装配/断言迁移；通过数与行为对应另从 JUnit 和测试清单核对。
git diff --stat $base -- '**/*Test*.kt' '**/test/**' '**/*Test*/**'
if ($LASTEXITCODE -ne 0) { throw '读取测试差异失败' }
git diff --check
if ($LASTEXITCODE -ne 0) { throw '未暂存差异含空白错误' }
git diff --cached --check
if ($LASTEXITCODE -ne 0) { throw '暂存差异含空白错误' }
```

同时查看 `git diff --cached`，防止暂存候选与工作树不一致；未跟踪文件按 P1 清单或 E3 helper 纳入。R2 对每个仍有消费者的旧声明说明去向，不能自动删除；R4 比较测试名称、断言、故障注入与执行统计，删除重复装配代码不要求用无意义新增行补齐。

---

## 开工前置条件

下列条件约束实际代码实施，不阻断方案文档定稿。执行顺序为 P1 候选清单 → P2 验证候选续修 → 获授权后提交续修与文档 → P4 固定基线；P5 在 A3 的真实迁移验收前完成。任何缺口都要明确记录，不得通过丢弃未提交工作、长期 `stash`、清数据或自动改历史发行物来消除。默认在保留当前改动的工作分支实施；未经明确授权不直接在 `main` 上开始产品重构。

| # | 前置条件 | 完成判据 |
| --- | --- | --- |
| P1 | **保存续修候选。** 重新读取 `git status --porcelain`、已跟踪差异及未跟踪源文件，不冻结旧的 147 项计数。形成精确源码清单和逐文件 SHA-256，包含本轮拟纳入的全部续修；排除密钥、真实库、缓存和构建产物。把 `HEAD` 导出到 `.reports/drafts/refactor-baseline/candidate/`，按清单覆盖修改/新增文件并移除清单中明确删除的源码，得到不依赖原工作树构建输出的候选副本；删除仅作用于这份新建副本，不动原工作树。 | 有 `source-manifest.json`、候选副本与原工作树内容比对结果；原改动仍完整存在 |
| P2 | **验证候选续修。** 在 P1 候选副本上运行诊断报告第六节的验证命令。不能用不含续修的干净旧 `main` 代替。全新测试执行时加 `--rerun-tasks`，逐条检查退出码；本机不能运行的门禁记录原因，不能写成通过。验证后重新校验清单，源文件变化则相关门禁重跑。 | 候选源指纹、命令、退出码和测试统计一致；获授权后按主题精确提交，提交内容与已验清单一致 |
| P3 | **固定设计版本。** 三份方案文档随候选续修审阅并按授权提交；保留未获授权提交的现有改动，不自动提交或推送。后续实施提交引用同一版本的设计。 | 三份文件及候选续修在选定工作分支的固定 SHA 上可查；与无关工作隔离 |
| P4 | **记录实施基线。** 在 P2/P3 已验证的提交上复验现有模块矩阵，保存到 `.reports/drafts/refactor-baseline/`。此时还没有 `application/importer`，不得调用它们。记录固定 SHA、源清单、JDK/SDK、实际源根、测试 total/pass/fail/error/skip、缓存状态、Debug APK SHA-256、迁移校验、Lint、Release/桌面构建和解析器回归结果。 | 有 `baseline-sha.txt`、`source-manifest.json`、`tests.txt`、`apk-sha256.txt`、`regression.txt`；后续以该 SHA 比较，CI 使用实际 PR base SHA |
| P5 | **取得真实库一致性副本。** 优先使用 Windows 应用正常退出并完成写入后的 `%LOCALAPPDATA%\ShitiQuiz\quiz.sqlite`，或 SQLite 备份 API；有 WAL 时不得只热拷主文件。Android 私有库仅在已有合法可读条件下取得，可调试构建可用 `run-as com.shiti.quiz`，不可读时记录缺口，不重装、不清数据。只对副本按 `(?i)(api.?key\|password\|token\|secret\|credential)` 脱敏，检查嵌套设置，不打印值；不复制独立凭证文件。 | `.reports/drafts/refactor-baseline/user-db/quiz.sqlite` 有来源平台/版本/时间/schema/SHA-256 记录；`integrity_check` 为 `ok`、`question` 非空。旧 schema 在额外副本按当前迁移链升级后再审计；真实副本不入库、不上传。缺样本时 A3/D 的真实升级验收保持未完成 |
| P6 | **保留历史发行物。** 现有跟踪 APK 与 `/release/*.apk` 忽略新增文件可以合法共存。本轮默认保留全部历史跟踪、本地发行物和忽略规则；无需先决定归档策略。调整归档另行获得明确授权，不把本方案当作删除或 `git rm --cached` 的许可。 | `git ls-files release/` 与历史产物内容保持原样，F5 只阻止新增禁入文件 |

P4 完成后，把固定提交哈希写入 `baseline-sha.txt`，执行本地门禁时以 `-BaseRef` 传入。方案头部保留调研起点，并另记正式实施基线；不把工作树内容错误归属于 `2728e78`。本轮只完成方案复核，不把 P1–P6 标成已执行。

---

## 开工前必须知道的七件事

这些是调研中确认的、会直接影响实施顺序的事实。

| 事实 | 对计划的影响 |
| --- | --- |
| Android 随机练习**逐题提交时已经落盘**：`submitPracticeQuestion` 末尾调用 `upsertPracticeSessionRecord()` + `persist()`（`StudySessionController.kt:677-679`）。 | "随时结束保存已答记录"不需要新事务。现有 `endPracticeSessionSavingSequentialProgress()` 已能做到，只需接到新按钮上。 |
| Android `nextQuestion()` 用 `coerceAtMost(maxIndex)` 截断（`StudySessionController.kt:472-479`），`count = questionCount.coerceIn(1, filteredItems.size)`（`:324`）。桌面 `StudySession.refs` 是 `val`，无追加方法，`jump` 限制在 `range` 内（`StudySession.kt:111-114`）。 | "刷完一遍继续下一轮"是两端都要改的**会话结构变更**，不是改个数字。 |
| 桌面首页目前没有一键「继续上次」；顺序进度只在非考试、非随机且无外部 launch 时保存，`progressMap()` 还是 data 的 internal API。 | B5 增加公开只读快照与版本化 continuation metadata，恢复完整范围、模式和位置，不跨模块直接读 internal API。 |
| `learning_entry.entry_id` **没有 UNIQUE 约束**，只有非唯一索引（`LearningState.sq:27`）。记录幂等靠 `(state_key, entry_key)` 主键，`entry_key` 由应用层拼成 `record:<id>#<ordinal>`。 | 想用数据库约束兜底"只结算一次"，需要新增 `3.sqm` 并跑迁移校验。 |
| 共享 `StudyStore.settleExam` 未清草稿；Android 现有持久化路径已用真实事务同时写记录、错题和草稿删除，并有 before/after 写入故障钩子。 | C2 补齐共享契约；C3 迁入用例时必须保留 Android 已有的原子性、contentRevision、失败重试和三键观测，不能把现有保障重构掉。 |
| 外部解析器回归 runner 是**独立 Gradle 工程**，通过 `srcDirs` 直接引用 `shared/core` 源码（`test/native-parser-regression/runner/build.gradle:29-40`）。 | 移动 `parser` 包会让 runner 编译失败，必须与模块拆分同一提交内修改 `srcDirs`。 |
| `StudyRecord`、`StudyAnswerResult`、`StudyRecordSummary` 定义在 `:shared:data` 的 `StudyModels.kt`，该文件只依赖 `Question` 与 `java.util.UUID`；`:shared:core` 内对这三个类型**零引用**（`rg` 核实）。 | 可以在定义端口之前先把三个类型迁到 `:shared:core`，让 `:shared:application` 从一开始就不依赖 `:shared:data`，全程不需要临时反向依赖。 |

---

## 文件结构总览

### 新增模块

```text
apps/android/shared/application/
  build.gradle.kts                       # KMP，androidTarget + jvm("desktop")，jvmAndAndroidMain
  src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/
    StudyQueries.kt                      # StudyQueries / GetStudyRecord，本轮仅记录详情查询
    ExamSettlementResult.kt              # Saved / AlreadySaved / StorageFailure
    SubmitExam.kt                        # 本轮唯一迁入的共享写用例
    ports/
      StudyRepositoryPort.kt             # 用例需要的读写接口，由 :shared:data 实现
  src/desktopTest/kotlin/com/shiti/quiz/application/
    SubmitExamTest.kt
    InMemoryStudyRepository.kt           # 内存实现
apps/android/shared/importer/
  build.gradle.kts                       # KMP，接收 PDFBox / kxml2 依赖
  src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/importer/   # 按 A2 逐文件迁移，纯领域规则留 core
  src/commonMain/kotlin/com/shiti/quiz/importer/parser/PdfTextExtractor.kt
  src/androidMain/kotlin/com/shiti/quiz/importer/parser/PdfTextExtractor.android.kt
  src/desktopMain/kotlin/com/shiti/quiz/importer/parser/PdfTextExtractor.desktop.kt
```

### 修改文件（按阶段）

| 阶段 | 文件 | 改什么 |
| --- | --- | --- |
| 0 | `apps/android/gradle/libs.versions.toml`、`buildLogic/`（含 `convention/`）、`build.gradle.kts`、`settings.gradle.kts` | 版本目录与约定插件，去掉五个 KMP 库模块的重复约定，其余宿主只迁依赖目录 |
| 0 | `.editorconfig`、`.github/dependabot.yml`、`.github/workflows/android-quality.yml` | 统一编辑器约定；依赖更新提醒；CI 保留 `apps/android/**` 并补 scripts 与工程约定路径 |
| A | `settings.gradle.kts`、`:composeApp` 与 `:app` 的 `build.gradle.kts` | 注册新模块并加依赖 |
| A | `apps/android/shared/data/src/commonMain/sqldelight/com/shiti/quiz/data/LearningState.sq` + 新建 `3.sqm` | `entry_id` 加唯一索引（见任务 A3） |
| B | `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt`、`apps/android/app/src/native/java/com/shiti/quiz/ui/app/ShitiAppShell.kt` | 四组导航、首页「直接开始」 |
| B | `apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/RandomPracticeQueue.kt`（新建） | 可循环的随机出题序列 |
| B | `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/StudySession.kt`、`apps/android/app/src/native/java/com/shiti/quiz/state/StudySessionController.kt` | 接入循环出题 |
| B | `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/SharedStudyPage.kt`、`apps/android/app/src/native/java/com/shiti/quiz/ui/screens/PracticeScreen.kt` | 「结束练习」按钮与结果页 |
| C | 移动 `apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/StudyModels.kt` 中三个学习类型到 `apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/` | 先于端口定义，保证 `application` 不依赖 `data` |
| C | `shared/data/build.gradle.kts`、`StudyStore.kt`、新增 `SqlStudyRepository.kt` | `data` 依赖 `application` 并实现 `StudyRepositoryPort` |
| C | `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt` | `submitExam` 委托到用例 |
| D | `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/records/RecordsWorkspace.kt`、`apps/android/app/src/native/java/com/shiti/quiz/ui/screens/RecordDetailScreen.kt` | 改走查询契约 |
| D | `apps/android/app/src/native/java/com/shiti/quiz/MainActivity.kt`、`apps/android/desktopApp/src/main/kotlin/com/shiti/quiz/desktop/Main.kt` | 宿主装配 |
| E | `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt`、`StudySessionHost.kt` | 删除被用例取代的 `persistExamSettlement`；审计未引用代码 |
| F | data/composeApp/desktopApp 的测试源集与 `shared/data/src/desktopTestFixtures/`，实际重复装配文件见 F2 | 共享普通建库夹具，保留专用驱动及故障注入 |
| F | 新建 `docs/universal/维护手册.md`；修改 `docs/universal/架构说明.md`、`docs/README.md`、`CONTRIBUTING.md` | 一页式维护入口；替换过期的迁移顺序；索引 |
| F | 新建 `.github/pull_request_template.md`、`scripts/check-pr.ps1`；修改 `.github/workflows/android-quality.yml` | PR 模板与提交说明校验 |
| F | 新建 `test/fixtures/README.md`、`scripts/verify-fixtures.ps1` | 夹具清单与完整性校验 |
| F | `scripts/run-local-gates.ps1` | 一条命令跑完所有本地门禁 |

---

## 阶段 0：工程基线

目标：先把构建脚本里的重复约定收口，再往里加两个新模块。**本阶段不改业务行为、版本或产物身份配置。** 完成后，新增一个 KMP 模块只需在 `build.gradle.kts` 里写一行 `plugins { id("shiti.kmp.library") }` 加自己的依赖。

当前基线（`rg` 核实）：`compileSdk = 34`、`minSdk = 26`、`jvmTarget = "17"`、`jvmAndAndroidMain by creating` 这几段在五个现有 KMP 库模块里各复制了一份；没有版本目录、约定插件、`.editorconfig`、依赖更新配置；CI 的路径过滤不包含 `scripts/**`。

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
coreKtx = "1.13.1"
activityCompose = "1.9.0"
splashscreen = "1.0.1"
composeBom = "2024.06.00"
composeCompiler = "1.5.14"
googleMaterial = "1.12.0"
ratex = "0.1.15"
junit = "4.13.2"
robolectric = "4.12.2"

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
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-core-splashscreen = { module = "androidx.core:core-splashscreen", version.ref = "splashscreen" }
androidx-compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { module = "androidx.compose.ui:ui" }
androidx-compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
androidx-compose-foundation = { module = "androidx.compose.foundation:foundation" }
androidx-compose-material-icons-extended = { module = "androidx.compose.material:material-icons-extended" }
androidx-compose-material3 = { module = "androidx.compose.material3:material3" }
androidx-compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
androidx-compose-ui-test-manifest = { module = "androidx.compose.ui:ui-test-manifest" }
google-material = { module = "com.google.android.material:material", version.ref = "googleMaterial" }
ratex-android = { module = "io.github.erweixin:ratex-android", version.ref = "ratex" }
junit = { module = "junit:junit", version.ref = "junit" }
robolectric = { module = "org.robolectric:robolectric", version.ref = "robolectric" }
coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-multiplatform = { id = "org.jetbrains.kotlin.multiplatform", version.ref = "kotlin" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
jetbrains-compose = { id = "org.jetbrains.compose", version.ref = "compose" }
sqldelight = { id = "app.cash.sqldelight", version.ref = "sqldelight" }
```

- [ ] **步骤 2：** 根 `build.gradle.kts` 的 `plugins` 块改为 `alias(libs.plugins.xxx) apply false` 形式（`xxx` 为 `[plugins]` 里的键名，中划线换点号）。
- [ ] **步骤 3：** 七个模块的 `build.gradle.kts` 中，硬编码坐标改为 `libs.xxx`。只替换坐标字面量，**不动** `sourceSets`、`android {}`、`sqldelight {}` 块，那些留给 0.2。
- [ ] **步骤 4：** 运行 `.\gradlew.bat help --offline` 确认脚本可解析，再跑 `.\gradlew.bat :shared:data:desktopTest :app:compileNativeDebugKotlin`。同时构建 `:app:assembleNativeDebug`；依赖版本、SDK/JVM 配置、Manifest、DEX 与资源不得出现非预期变化。前后分别记录 APK SHA-256 作为产物身份，不以哈希或大小相同作为功能等价的唯一证据。
- [ ] **步骤 5：提交。** `git commit -m "build: adopt version catalog"`

> 保留 BOM 管理的无版本 Compose 坐标，模块继续使用 `platform(libs.androidx.compose.bom)`；`kotlinCompilerExtensionVersion = libs.versions.composeCompiler.get()`。Compose 插件提供的 `compose.desktop`、`compose.material3` 等仍使用插件访问器。实际执行时再次比对源文件依赖清单，原则是“搬位置，不升级”。

### 任务 0.2：提取兼容现有工具链的约定插件

**文件：** 新建 `apps/android/buildLogic/settings.gradle.kts`、`buildLogic/convention/build.gradle.kts`、`buildLogic/convention/src/main/kotlin/`；修改根 `settings.gradle.kts` 与现有 KMP 模块脚本。

- [ ] **步骤 1：** 根 `pluginManagement` 内注册 `includeBuild("buildLogic")`。included build 使用现有仓库配置与同一份版本目录，插件依赖版本不得另开来源。
- [ ] **步骤 2：** 创建 `shiti.kmp.library` 约定插件。只提取目前重复且值一致的部分：KMP + Android library 插件、androidTarget、desktop JVM target、JVM 17 编译目标、三条现有 source-set dependsOn 边、compileSdk 34、minSdk 26、Java 17。Kotlin 编译目标沿用当前 KotlinCompile 任务级 kotlinOptions 配置，不将 jvmTarget 放在公共 compilerOptions 中。namespace、各模块专用依赖、Compose 插件与 SQLDelight 配置留在各自模块。
- [ ] **步骤 3：** 约定插件工程根据其实际代码声明所需 Gradle 插件编译及运行类路径，不预设 compileOnly 一定可用。先执行 included build 的配置/编译验证及主工程 `help --offline`，确认没有插件类加载和版本冲突。若本机缓存缺少 kotlin-dsl 所需依赖，明确记录缺少的构件，按既有联网权限补齐；不得以升级工具链规避。
- [ ] **步骤 4：** 先迁 `shared/data`，完整保留现有 sourceSets 内依赖、sqldelight 配置与 Android namespace。运行 `:shared:data:desktopTest :app:compileNativeDebugKotlin`；源集图和依赖解析保持一致后再迁下一个模块。
- [ ] **步骤 5：** 依次迁现有 `shared/core`、`shared/ai`、`shared/cloud` 与 `composeApp`，每迁一模块跑对应 desktopTest；composeApp 自有 Compose 配置原样保留。A1/A2 中新建的 application/importer 从创建时应用此插件，不计作本阶段已迁模块。`app` 为 Android application、`desktopApp` 为 JVM application，不能套用 KMP library 插件；本阶段不凭空注册未实现的 Android application 约定插件。
- [ ] **步骤 6：** 完成 `help --offline`、全量现有测试、Android Debug 构建与桌面编译，比较前后模块依赖、source-set、Manifest 和已声明 SDK/JVM 目标。仅在这些验证通过后将本任务标为完成。

**本任务的完整新增代码与固定夹具。** 下列内容是实施时的目标代码，须按上述红灯→实现→绿灯步骤编译运行，本轮文档复核未运行这些测试。

先在 `apps/android/gradle/libs.versions.toml` 的现有节内补入下列两个库别名。若原方案已有 camelCase 的同义别名，以这里的 kebab-case 为唯一键并更新引用，不能同时保留两个版本来源。

```toml
[libraries]
android-gradle-plugin = { module = "com.android.tools.build:gradle", version.ref = "agp" }
kotlin-gradle-plugin = { module = "org.jetbrains.kotlin:kotlin-gradle-plugin", version.ref = "kotlin" }
```

### 文件 1：`apps/android/buildLogic/settings.gradle.kts`

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "shiti-build-logic"
include(":convention")
```

### 文件 2：`apps/android/buildLogic/convention/build.gradle.kts`

```kotlin
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    `kotlin-dsl`
}

group = "com.shiti.quiz.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "17"
}

dependencies {
    implementation(libs.android.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("shitiKmpLibrary") {
            id = "shiti.kmp.library"
            implementationClass = "ShitiKmpLibraryConventionPlugin"
        }
    }
}
```

### 文件 3：`apps/android/settings.gradle.kts`

以下是阶段 0 对当前主工程 settings 的完整目标内容；到 A1/A2 才分别追加 application/importer include，不能现在引用尚未创建的模块。

```kotlin
pluginManagement {
    includeBuild("buildLogic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ShitiQuiz"
include(":app")
include(":shared:core")
include(":shared:data")
include(":shared:ai")
include(":shared:cloud")
include(":composeApp")
include(":desktopApp")
```

### 约定插件：`apps/android/buildLogic/convention/src/main/kotlin/ShitiKmpLibraryConventionPlugin.kt`

```kotlin
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

class ShitiKmpLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")
            pluginManager.apply("com.android.library")

            tasks.withType<KotlinCompile>().configureEach {
                kotlinOptions.jvmTarget = "17"
            }

            extensions.configure<KotlinMultiplatformExtension> {
                androidTarget()
                jvm("desktop")
                sourceSets {
                    val common = getByName("commonMain")
                    val shared = maybeCreate("jvmAndAndroidMain")
                    shared.dependsOn(common)
                    getByName("androidMain").dependsOn(shared)
                    getByName("desktopMain").dependsOn(shared)
                }
            }

            extensions.configure<LibraryExtension> {
                compileSdk = 34
                defaultConfig {
                    minSdk = 26
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
        }
    }
}
```

以上三个构建文件加一份插件源码组成完整最小配置，**不需要**再建空的 buildLogic 根 build.gradle.kts。没有注册 Android application 约定插件，因为本任务没有实现它。namespace、Compose 与 SQLDelight 配置留在具体模块。

实施主工程 settings 时只插入已展示的 includeBuild，其余现有内容保留；上面的完整内容便于核对。根插件别名采用 `alias(libs.plugins.xxx) apply false`，不能写 `version false`。原模块改用 `id("shiti.kmp.library")` 后删除与插件重叠的 sourceSets 创建、target 与 Android/JVM 公共配置；依赖块中的 `jvmAndAndroidMain` 改为 `by getting`，避免重复创建。

任务验收至少包括 included build 编译、主工程 `help --offline`、data 测试与 Android 编译，再逐模块迁移。若遇插件已在类路径但版本未知，先核对根 alias 及 convention implementation 是否均引用同一版本目录，不能通过增加第二份插件版本或删除所需运行依赖绕过。只迁这个约定，不改变任何业务代码或依赖版本。

- [ ] **步骤 7：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "build: add KMP library convention plugin"`。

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

[*.ps1]
end_of_line = crlf
charset = utf-8-bom

[*.bat]
end_of_line = crlf
charset = utf-8
```

> `*.ps1` 的 BOM 保留 PowerShell 5.1 读取既有中文回归脚本的兼容性；新增门禁以 PowerShell 7 执行。`.bat` 保持无 BOM，避免把 BOM 当作首条命令。只新增约定，不批量重写既有文件的编码或换行。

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

### 任务 0.4：补齐 CI 触发范围与新增模块验证

**文件：** `.github/workflows/android-quality.yml`。

- [ ] **步骤 1：** 在 `on.pull_request.paths` 与 `on.push.paths` 中均保留现有过滤并加入以下路径。过滤路径始终相对仓库根，与 step 的 working-directory 无关：

```yaml
      - "scripts/**"
      - ".editorconfig"
      - ".github/dependabot.yml"
      - ".github/pull_request_template.md"
      - "CONTRIBUTING.md"
```

现有 `apps/android/**` 已覆盖 `apps/android/buildLogic/**` 与版本目录，无需增加错误的根级 `buildLogic/**`。不要修改 GitHub Pages 的手动部署约束。

- [ ] **步骤 2：** 共享测试 job 当前为 Ubuntu，E3/F5/F6 的 PowerShell 步骤均显式写 `shell: pwsh`。需要基线比较的 checkout 设置 `fetch-depth: 0`，PR 使用事件 base SHA，push 使用事件 before SHA，手动执行显式提供固定 SHA；没有基线时失败并报告，不退回猜测的 `HEAD~1`。
- [ ] **步骤 3：** A1/A2 创建模块时，同任务把 `:shared:application:desktopTest` 与 `:shared:importer:desktopTest` 加入 CI 共享测试命令，不能在模块不存在的 0.4 就调用。保留现有 Compose UI、Android 单测/Lint/Release、公式专项、instrumentation 与 Windows 打包 job。
- [ ] **步骤 4：** 本地核对 YAML 结构、触发路径与现有命令；获授权推送后，在实际功能 PR 上验证 CI 运行。不为测试触发器创建空 PR、合并说明文件或删除文件。未执行远端 CI 就记录“待远端验证”，不影响文档定稿，不能冒充通过。
- [ ] **步骤 5：提交。** `git commit -m "ci: watch build logic and scripts"`。

### 任务 0.5：大文件拆分原则

**本任务不产出代码**，只定规则，后续阶段按规则拆。当前体量：`ImportScreen.kt` 5310 行、`PracticeScreen.kt` 4487 行、`QuizBackupManager.kt` 2091 行、`MeScreen.kt` 1907 行、`StudySessionController.kt` 1838 行、`App.kt` 1008 行。

| 规则 | 说明 |
| --- | --- |
| 改哪个文件，就拆哪个文件 | 不做独立的"大拆分"提交。阶段 B 改 `PracticeScreen.kt` 时顺手把「结束练习」按钮及其对话框拆到 `practice/PracticeExitDialog.kt`。 |
| 拆出来的文件必须有单一职责 | 以"这段代码为什么存在"命名，不以"这段代码在屏幕哪里"命名。`PracticeExitDialog.kt`、`RandomPracticeLauncher.kt` 是好名字；`PracticeScreenPart2.kt` 不是。 |
| Compose 屏幕文件不超过 800 行 | 超过就按"状态 + 事件"拆成 `XxxScreen.kt`（组合）与 `XxxState.kt`（`remember` 与回调）。不强制一次性达标，每次改动净减即可。 |
| `state/` 下的控制器不超过 1200 行 | 超过就按业务动作拆。`StudySessionController` 可拆出 `PracticeSubmission.kt`、`ExamSettlement.kt`、`SequentialProgress.kt`，通过 Kotlin 扩展函数或拆分 Host 接口实现。 |
| 新文件不超过 400 行 | E3 对新增文件检查；纯移动与专用测试夹具按真实消费者和职责审阅，不靠改名隐藏新代码。 |

在任务 E3 的 `check-boundaries.ps1` 里追加一段，对**本次提交新增的 `.kt` 文件**检查行数：

```powershell
$changed = @(Get-PlanChangedFiles -Root $root -BaseRef $base -AddedOnly |
    Where-Object { $_ -match '\.kt$' })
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
- [ ] **步骤 3：** 模块骨架先保持无生产占位声明；若当前工具链确需源文件，直接放入 C1 的真实端口声明并以本任务测试覆盖，不新增无人引用的 DataMarker。
- [ ] **步骤 4：** app 的 dependencies、composeApp 的 jvmAndAndroidMain.dependencies、desktopApp 的 dependencies 显式加入 `implementation(project(":shared:application"))`，避免 C3/C4/D2 使用接口时依赖不可见。更新 CI 共享测试任务；运行 `.\gradlew.bat :shared:application:compileKotlinDesktop :app:compileNativeDebugKotlin :desktopApp:compileKotlin`，预期 `BUILD SUCCESSFUL`。

- [ ] **步骤 5：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "feat(build): add :shared:application module skeleton"`。

### 任务 A2：迁移文件解析实现并保留领域答案规则

**文件：** 新建 `shared/importer/build.gradle.kts`；修改根 settings、core 构建脚本、各调用方依赖与外部 runner；迁移相关源码与测试。

- [ ] **步骤 1：** 先记录 `core` 对 importer 包的实际引用。当前 `AnswerEvaluator` 和 `CompositeQuestionSupport` 引用了 `AnswerTokenParser`。将该 object 从现有 `AnswerParser.kt` 拆到 **core 内** 独立文件，保持 `com.shiti.quiz.importer.parser` 包名与全部行为；`ParsedAnswerEntry` 与真正文档答案解析器随 importer 迁出。拆分后确认 token 规则不依赖将迁出的解析实现，先跑核心领域与答案解析相关现有测试。不得向 core 添加 importer 依赖。
- [ ] **步骤 2：** settings 注册 `include(":shared:importer")`。新模块应用约定插件、依赖 core，承接现有 PDFBox Android、PDFBox desktop、kxml2 依赖，以及迁入测试实际需要的依赖；版本来自版本目录。
- [ ] **步骤 3：** 按文件迁移 `parser/assets/score/validate` 中的文件解析实现，不能按文件夹一刀切搬走步骤 1 保留的规则。保留领域模型，以及 `assets/ImportedContent.kt`、`assets/QuestionImageMarker.kt`、`assets/QuestionImageBinder.kt` 的纯模型/规则在 core（AI 与 cloud 正在消费这些公共类型），只把 `assets/DocumentAssetDecoder.kt` 的文档解码实现迁出；不要给 AI/cloud 加 PDFBox 解析模块依赖来补救目录搬迁。将 `PdfTextExtractor` 的 commonMain expect、androidMain actual、desktopMain actual 与其 policy 一起迁移，保持三者在同一模块。对 `rg --files` 发现的未跟踪续修文件使用等效保留式移动，不能假定 `git mv` 能移动未跟踪文件。
- [ ] **步骤 4：** 迁移直接测试文件解析实现的现有测试到 importer 对应测试源集；纯领域/判分测试留在 core。若测试通过 internal 或 friend 访问实现，迁移后保持对应测试位于实现所属模块，不把生产实现改为 public 仅为让测试过。新模块配置 kotlin-test / JUnit，保留 Android 离线 PDF 回归覆盖。
- [ ] **步骤 5：** 外部 runner 的 srcDirs 同时包含 core 与 importer 的 `commonMain`、`jvmAndAndroidMain`、`desktopMain` 源码目录；保留当前 `-Xmulti-platform` 与原依赖版本。避免对同一文件重复挂源。app、composeApp、desktopApp 按实际直接使用关系添加 importer 依赖；使用 `implementation` 依赖不代表能绕过公开签名依赖，需要通过编译确认。
- [ ] **步骤 6：** 跑 `:shared:core:desktopTest :shared:importer:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest :composeApp:desktopTest :app:testNativeDebugUnitTest :app:compileNativeDebugKotlin`，再跑现有外部解析器回归脚本。测试数量按迁移前后分模块重新统计，合计不得减少，原用例与样本必须全部通过。仅在脚本输出证实后报告当前用例数，不固定以历史数代替执行结果。

- [ ] **步骤 7：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "refactor(core): move file parsing into :shared:importer"`。

### 任务 A3：审计并约束学习记录 ID，避免唯一冲突造成静默覆盖

**文件：** `LearningState.sq`、新增 `3.sqm`、`NormalizedStudyState.kt` 与迁移/存量兼容测试。原 `databases/1.db` 保留。

- [ ] **步骤 1：** 在旧 schema 上先添加两个真正可区分前后行为的测试。其一使用驱动级普通 `INSERT` 绕过 `hasRecord`，用同一 state_key/entry_id、不同 entry_key/position 写两条记录；其二通过现有 `saveArray`/备份导入路径输入重复 ID 且 payload 不同的合法历史记录。第一条证明约束实际存在；第二条证明加约束后不会因 `INSERT OR REPLACE` 静默丢失第一条记录。原方案仅调两次 `insertRecord` 的测试可作为应用幂等测试保留，不能充当 schema 唯一性验证。
- [ ] **步骤 2：** 在脱敏真实库副本中同时检查 normalized `learning_entry` 与可能尚未规范化的 `legacy_state.study_records` / opaque partition。记录每种格式的数量、重复 ID 和 payload 差异。真实副本中没有重复也不能证明全部用户数据都无重复，必须保留步骤 1 的合成历史夹具。
- [ ] **步骤 3：** **停止点 1/3。** 任何历史路径发现重复 ID，先明确无损处置规则与恢复证据，补入迁移和以后导入/全量保存的统一兼容路径，再继续约束。不得只凭 position 最小就删除其他不同 payload；若业务确认两条确是同一答卷，必须证明保留内容完整，否则保存冲突副本或重分配稳定 ID 并维护引用。无明确规则时保留停止状态，不加索引。
- [ ] **步骤 4：** 将唯一约束限定在需要幂等的学习记录分区，不改变收藏/错题等其他 collection 的历史重复语义。对应调整普通插入/更新的冲突策略：同记录 ID 再交卷应返回首次结果，不允许用 OR REPLACE 覆盖首次记录；兼容整包写入必须执行步骤 3 的统一规则，不能把冲突交给隐式替换。修改 fresh schema 和新增迁移时确保两者最终结构一致。
- [ ] **步骤 5：** 使用现有 SQLDelight 任务完成接口生成和迁移校验；二者的任务依赖按 Gradle 声明执行，不宣称“先生成接口”是 schema 校验的必然算法前提。额外用旧格式内容夹具跑数据库真实升级并验证数据内容，不能以空 schema 迁移比较替代数据迁移验收。旧 `1.db` 不变；不运行生成新 schema 快照的任务。
- [ ] **步骤 6：** 跑 data 全量测试、Android 存量/备份/考试回归、外部解析器回归；检查 migration/fresh 两条路径均满足同样约束。代码回退不自动降级用户数据库；发布后如需撤销索引应使用后续版本的显式前向迁移，不能声称 SQLite 本身不支持 DROP INDEX。

**本任务的完整新增代码与固定夹具。** 下列内容是实施时的目标代码，须按上述红灯→实现→绿灯步骤编译运行，本轮文档复核未运行这些测试。

索引建议限定学习记录分区：

```sql
CREATE UNIQUE INDEX learning_entry_record_id
ON learning_entry(state_key, entry_id)
WHERE state_key = 'study_records' AND entry_id IS NOT NULL;
```

该语句必须同时进入 fresh `LearningState.sq` 和新 `3.sqm`。**它本身不解决存量重复 ID，也不能阻止 INSERT OR REPLACE 覆盖已有行。** 下面的测试验证约束实际存在与迁移失败不丢字节；正式放行仍需要前文 A3 的重复 ID 无损处置、兼容导入写入策略和完整历史库升级测试。

### 文件：`shared/data/src/desktopTest/kotlin/com/shiti/quiz/data/RecordIdUniquenessTest.kt`

```kotlin
package com.shiti.quiz.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class RecordIdUniquenessTest {
    private fun <T> withDriver(block: (JdbcSqliteDriver) -> T): T {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        return try { block(driver) } finally { driver.close() }
    }

    // 固定的 v3 learning_entry 结构，取自当前 2.sqm；不从待测的新 .sq 动态生成。
    private fun createVersionThreeLearningTable(driver: SqlDriver) {
        driver.execute(null, """
            CREATE TABLE learning_entry (
              state_key TEXT NOT NULL,
              entry_key TEXT NOT NULL,
              position INTEGER NOT NULL,
              bank_id TEXT,
              question_id TEXT,
              entry_id TEXT,
              timestamp INTEGER NOT NULL,
              title TEXT NOT NULL,
              source TEXT NOT NULL,
              total INTEGER NOT NULL,
              correct INTEGER NOT NULL,
              payload TEXT NOT NULL,
              PRIMARY KEY (state_key, entry_key)
            )
        """.trimIndent(), 0)
        driver.execute(null, "PRAGMA user_version = 3", 0)
    }

    private fun insertRow(
        driver: SqlDriver,
        stateKey: String,
        entryKey: String,
        entryId: String,
        title: String,
        payload: String
    ) {
        driver.execute(null, """
            INSERT INTO learning_entry(
              state_key, entry_key, position, bank_id, question_id, entry_id,
              timestamp, title, source, total, correct, payload
            ) VALUES (?, ?, 7, 'old-bank', NULL, ?, 123, ?, '考试', 2, 1, ?)
        """.trimIndent(), 5) {
            bindString(0, stateKey)
            bindString(1, entryKey)
            bindString(2, entryId)
            bindString(3, title)
            bindString(4, payload)
        }
    }

    @Test
    fun freshSchemaRejectsDuplicateIdEvenWhenOrdinalDiffers() = withDriver { driver ->
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)
        val firstPayload = """{"id":"same","title":"第一次","future":"保留"}"""
        insertRow(driver, "study_records", "record:same#0", "same", "第一次", firstPayload)
        val before = database.learningStateQueries.selectLearningEntries("study_records").executeAsList()

        assertFails {
            insertRow(driver, "study_records", "record:same#1", "same", "第二次", """{"id":"same"}""")
        }

        val after = database.learningStateQueries.selectLearningEntries("study_records").executeAsList()
        assertEquals(before, after)
        assertEquals(firstPayload, after.single().payload)
    }

    @Test
    fun indexMigrationPreservesHistoricalPayloadAndMetadata() = withDriver { driver ->
        createVersionThreeLearningTable(driver)
        val database = DatabaseFactory.create(driver)
        insertRow(driver, "study_records", "record:old#0", "old", "旧题库答卷",
            """{"id":"old","futureMetadata":{"keep":true}}""")
        val before = database.learningStateQueries.selectLearningEntries("study_records").executeAsList()
        // 3.sqm 对应 schema 3 -> 4；只验证本次增索引迁移，不声称覆盖整个旧库结构。
        assertEquals(4L, QuizDatabase.Schema.version)

        database.transaction {
            QuizDatabase.Schema.migrate(driver, 3L, 4L)
        }

        assertEquals(before,
            database.learningStateQueries.selectLearningEntries("study_records").executeAsList())
        assertFails {
            insertRow(driver, "study_records", "record:old#1", "old", "不应写入", "{}")
        }
        assertEquals(before,
            database.learningStateQueries.selectLearningEntries("study_records").executeAsList())
    }

    @Test
    fun uniquenessDoesNotChangeOtherCollectionsDuplicateSemantics() = withDriver { driver ->
        QuizDatabase.Schema.create(driver)
        val database = DatabaseFactory.create(driver)

        insertRow(driver, "favorite_questions", "favorite#0", "same", "第一次", "{\"keep\":1}")
        insertRow(driver, "favorite_questions", "favorite#1", "same", "第二次", "{\"keep\":2}")

        assertEquals(2,
            database.learningStateQueries.selectLearningEntries("favorite_questions").executeAsList().size)
    }

    @Test
    fun rejectedDuplicateMigrationLeavesBothHistoricalPayloadsUntouched() = withDriver { driver ->
        createVersionThreeLearningTable(driver)
        val database = DatabaseFactory.create(driver)
        insertRow(driver, "study_records", "record:dup#0", "dup", "第一条", "{\"answer\":\"A\"}")
        insertRow(driver, "study_records", "record:dup#1", "dup", "第二条", "{\"answer\":\"B\"}")
        val before = database.learningStateQueries.selectLearningEntries("study_records").executeAsList()

        assertFails {
            database.transaction {
                QuizDatabase.Schema.migrate(driver, 3L, 4L)
            }
        }

        assertEquals(before,
            database.learningStateQueries.selectLearningEntries("study_records").executeAsList())
        assertEquals(2, before.size)
    }
}
```

最后一个用例是**停止点的诊断用例**：它证实“原样增加唯一索引遇到重复历史记录会拒绝升级，而不会帮我们无损合并”。不能凭这个预期失败被捕获就宣称 A3 完成。若审计或历史输入夹具出现重复，必须先制定无损规则并把最后一例替换为“真实迁移成功且所有历史信息可恢复”的断言；替换前不能提交可发行的索引迁移。正常 fresh 唯一性、保留元数据和其他分区语义测试继续保留。

`createVersionThreeLearningTable` 是本次索引迁移的最小固定夹具，不替代当前 `1.db` 的全量迁移校验，也不修改 `1.db`。正式实施还要运行 `verifyCommonMainQuizDatabaseMigration`、已有 v1 真实文件升级测试，以及旧 legacy/opaque 学习数据规范化路径。`Schema.migrate` 的调用本身不管理本例的 PRAGMA user_version；以上由明确传入的 3L/4L 选择迁移，生产驱动仍由其自身升级管理更新版本号。

- [ ] **步骤 7：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "feat(data): unique index on learning_entry.entry_id"`。

## 阶段 B：四组导航与「直接开始」

目标：学生打开应用能看到「刷题｜题库｜复习｜我的」，点「直接开始」随机出题、不限题数、随时结束。**本阶段沿用现有会话/存储路径**；阶段 C 只收口交卷，不宣称已收口其他写入。

### 任务 B1：共享的循环随机出题序列

**文件：** 新建 `apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/RandomPracticeQueue.kt` 与 `apps/android/shared/core/src/desktopTest/kotlin/com/shiti/quiz/core/study/RandomPracticeQueueTest.kt`。

- [ ] **步骤 1：先写失败测试。** 测试的红灯应来自新增类尚不存在，而非错误调用已有 API。固定种子保证可重复；题目身份与 B4 的每次作答身份分离：

```kotlin
package com.shiti.quiz.core.study

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RandomPracticeQueueTest {
    @Test fun cyclesWithoutRepeatingWithinEachRound() {
        val queue = RandomPracticeQueue(listOf("a", "b", "c"), 42L)
        val drawn = List(7) { queue.next() }
        assertEquals(setOf("a", "b", "c"), drawn.take(3).toSet())
        assertEquals(setOf("a", "b", "c"), drawn.drop(3).take(3).toSet())
        assertEquals(7, drawn.size)
    }
    @Test fun emptyPoolReturnsNull() {
        assertNull(RandomPracticeQueue(emptyList<String>(), 1L).next())
    }
    @Test fun singletonCanBeDrawnAcrossRounds() {
        val queue = RandomPracticeQueue(listOf("only"), 1L)
        assertEquals(List(4) { "only" }, List(4) { queue.next() })
    }
    @Test fun firstRoundPriorityIsKeptBeforeSeenQuestions() {
        val queue = RandomPracticeQueue(listOf("a", "b", "c"), 7L, setOf("b"))
        assertEquals("b", queue.next())
        assertEquals(setOf("a", "c"), List(2) { queue.next() }.toSet())
        assertEquals(setOf("a", "b", "c"), List(3) { queue.next() }.toSet())
    }
    @Test fun sameSeedProducesSameSequence() {
        val a = RandomPracticeQueue(listOf(1, 2, 3), 9L)
        val b = RandomPracticeQueue(listOf(1, 2, 3), 9L)
        assertEquals(List(20) { a.next() }, List(20) { b.next() })
    }
    @Test fun sourceMutationDoesNotChangePool() {
        val source = mutableListOf("a", "b")
        val queue = RandomPracticeQueue(source, 3L)
        source.clear()
        assertEquals(setOf("a", "b"), List(2) { queue.next() }.toSet())
    }
}
```

运行 `:shared:core:desktopTest --tests "*RandomPracticeQueueTest"`，记录红灯。

- [ ] **步骤 2：最小实现。**

```kotlin
package com.shiti.quiz.core.study

import kotlin.random.Random

/** 宿主按 bankId/questionId 去重后传入；仅选题，不持有作答或持久化状态。 */
class RandomPracticeQueue<T>(pool: List<T>, seed: Long, firstRoundPriority: Set<T> = emptySet()) {
    private val pool = pool.toList()
    private val random = Random(seed)
    private val priority = firstRoundPriority.toSet()
    private var round = this.pool.filter { it in priority }.shuffled(random) +
        this.pool.filterNot { it in priority }.shuffled(random)
    private var cursor = 0

    fun next(): T? {
        if (pool.isEmpty()) return null
        if (cursor == round.size) {
            round = pool.shuffled(random)
            cursor = 0
        }
        return round[cursor++]
    }
}
```

- [ ] **步骤 3：** 同一命令转绿，再运行 core 全套。新增测试验证关闭优先偏好时等同普通全池洗牌。B4 由单一会话 owner 消费此可变队列，不把它放进多个可回放的 data-class 快照中。
- [ ] **步骤 4：提交。** `git commit -m "feat(core): add cycling random practice queue"`。

### 任务 B2：Android 四组导航与旧路由兼容

**文件：** `apps/android/app/src/native/java/com/shiti/quiz/ui/app/ShitiAppShell.kt`；新建同目录 `AppRoute.kt` 与 `ReviewHubScreen.kt`；测试 `apps/android/app/src/testNative/java/com/shiti/quiz/ui/app/RouteSnapshotCompatibilityTest.kt`。

- [ ] **步骤 1：先锁定旧路由。** 当前 MainTab、AppRouteSnapshot 与 decoder 是文件 private；先等价提取到 AppRoute.kt 并改 internal，包名不变。**保留全部旧枚举常量名，尤其 Home**，只把 Home 展示标题改“刷题”；无需为显示文案重命名持久化枚举。已有 rememberSaveable 根/子页及字符串栈继续可读。测试使用旧版本字面量，而不是用新 encoder 生成旧样本：

```kotlin
package com.shiti.quiz.ui.app

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class RouteSnapshotCompatibilityTest {
    @Test fun legacyRouteNamesStillDecode() {
        assertEquals(MainTab.Home, decodeRouteSnapshot("Home\u001F\u001F")?.tab)
        assertEquals(MainTab.Practice, decodeRouteSnapshot("Practice\u001Fbank-1\u001F")?.tab)
        assertEquals(MainTab.Import, decodeRouteSnapshot("Import\u001F\u001F")?.tab)
        assertEquals("bank-2", decodeRouteSnapshot("BankList\u001Fbank-2\u001F")?.bankId)
        assertEquals("record-1", decodeRouteSnapshot("RecordDetail\u001Fbank-2\u001Frecord-1")?.recordId)
        assertNull(decodeRouteSnapshot("Unknown\u001F\u001F"))
    }
    @Test fun fourRootsHaveTheRequiredVisibleOrder() {
        assertEquals(listOf("刷题", "题库", "复习", "我的"),
            MainTab.entries.filter { it.showInBottomBar }.map { it.title })
    }
}
```

运行 `:app:testNativeDebugUnitTest --tests "*RouteSnapshotCompatibilityTest"`；提取后旧解码应通过，四根顺序断言在改导航前失败。不得为了制造红灯删旧 decoder。

- [ ] **步骤 2：** 底栏保留 Home（“刷题”）、BankList（“题库”）、新增 Review（“复习”）、Me（“我的”）四项并按此声明顺序排列。Practice 与 Import 设为子页，所有旧枚举常量仍存在且原页未删除。其余页面仍保持隐藏于底栏的原语义。
- [ ] **步骤 3：** 新 ReviewHub 复用 WrongBookScreen、FavoriteScreen、RecordsScreen 及所有现有回调/筛选；保存所选页签与滚动状态。记录详情返回 Records 页签，收藏/错题返回各自页签，不每次重置到第一项。fallbackBackTarget 对四根返回 null，对 Practice 返回 Home、Import 返回 BankList、三种复习页返回 Review；详情/设置等其他 fallback 原规则保全。
- [ ] **步骤 4：** 先接通首页“按范围练/继续上次/模拟考试”与题库详情原入口，再撤底栏旧项；直接开始在 B4 接通。题库标题栏接“导入题库”，空库继续保留导入/备份恢复。旧深链到 Practice/Import/RecordDetail 仍可打开。
- [ ] **步骤 5：** 重跑兼容测试与 Android 全套/Debug 构建；补 Android 根状态和返回栈恢复测试。旧枚举名不变可以避免 Enum 反序列化先于自定义 decoder 失败，不能仅靠字符串映射就宣称删枚举常量也兼容。
- [ ] **步骤 6：R1 逐项核对。**

| 旧入口 | 新去处与保全验收 |
| --- | --- |
| 底栏首页 | 底栏刷题，内部仍为 MainTab.Home |
| 底栏练习 | 首页按范围练、继续上次；B4 新增直接开始；题库详情练习入口保留 |
| 底栏导入 | 题库页导入按钮、首页空库导入；原导入设置/文件选择/校验/保存不变 |
| 错题本、收藏、学习记录快捷入口 | 复习三页签，旧路由和详情返回仍能到达对应页签 |
| 题库管理、搜索、题库核对、编辑 | 题库及其原子页，回调与筛选保留 |
| 考试、背题、斩题、笔迹、快速编辑、AI | 首页/题目/设置中原有效入口逐项保留，不因导航重排隐藏 |
| 文档识别、外观/刷题/错题偏好、数据管理、云备份、格式说明、关于 | 我的及原子页入口，备份与恢复路径保留 |

- [ ] **步骤 7：提交。** `git commit -m "refactor(android): four-tab navigation"`。

### 任务 B3：桌面导航改为四组

**文件：** `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt`。

- [ ] **步骤 1：** `NavSection`（77–81 行）改为 `STUDY("刷题")`、`LIBRARY("题库")`、`REVIEW("复习")`、`SYSTEM("我的")`。
- [ ] **步骤 2：** `AppPage`（83–97 行）调整归属：`Home("刷题首页")`、`Practice("按范围练")`、`Exam("模拟考试")` → `STUDY`；`Collections("错题本")`、`Records("学习记录")` → `REVIEW`；`Banks`、`Search`、`Import`、`Document` → `LIBRARY`；`Settings`、`Cloud`、`Format`、`About` → `SYSTEM`。
- [ ] **步骤 3：** 侧栏渲染（364–391 行）按新枚举自动分组，无需改动逻辑。
- [ ] **步骤 4：** 运行 `.\gradlew.bat :composeApp:desktopTest`，预期 `DesktopUiFlowTest` 等通过。若有测试断言旧标题文本，更新断言。
- [ ] **步骤 5：提交。** `git commit -m "refactor(desktop): four-section navigation"`

### 任务 B4：两端「直接开始」无限随机练习

**文件：** Android 的 `StudySessionController.kt`、`QuizRepository.kt`、`PracticeScreen.kt`、`HomeScreen.kt`、`ShitiAppShell.kt`；共享 Compose 的 `study/StudySession.kt`、`study/SharedStudyPage.kt`、`App.kt`；两端既有会话测试与 `DesktopUiFlowTest.kt`。路径前缀见本方案文件结构总览。

**共同契约。** 新增无限模式必须与已有“有限题数随机练习”区分。只绕过题量上限，保留当前范围、题型、即时/批量/背题、优先未练与切题偏好。选题身份为 `(bankId, questionId)`，作答身份为“本会话第几次出现”；同一题第二轮出现不能覆盖上一轮答案。已答数只统计成功提交次数，未提交、跳过、仅抽取不计入已答。先完成双端再作为一项任务提交。

- [ ] **步骤 1：先写 Android 失败回归。** 在既有 `QuizRepositoryStudyBoundaryTest` 复用真实的 `seedBank`、`single`、`repository/context` 装配。新增公开入口 `startUnlimitedRandomPractice()` 和只读状态 `isUnlimitedRandomPractice` 后，测试依次用现有 `toggleAnswer("A", multiple = false)`、`submitPracticeQuestion()`、返回 Unit 的 `nextQuestion()`。三题池提交三次后已答为 3；移动到第四次出现后仍为 3，第四次提交后才为 4。结束并重开存储，断言一条记录 `total=4`、四个 questionResults、来源正确。
- [ ] **步骤 2：** 从现有 `startPracticeSession` 提取完整装配流程，而非只复制六个字段：flush ink → 保存被替换会话的顺序进度/已答记录 → 建来源与会话键 → 重置答案、批量状态、record ID。新入口失败时保留旧会话；所有有限练习、新会话、结束及 reset 路径清除无限队列。
- [ ] **步骤 3：** 从真实 `activePracticePoolSources()` 按现有范围/题型取得候选，以 `isQuestionSlashed(bankId, question)` 排除斩题，按二元身份去重。只有 `practicePreferUnseenEnabled` 开启时才向 B1 传优先集合，不能先拼 unseen+seen 后又无差别洗牌。
- [ ] **步骤 4：** `practiceQuestions` 仍保持 `List<Question>`；首次与每次追加同步维护 `practiceQuestionSessionKeys`、`practiceQuestionBankIds` 和来源。给每次出现分配稳定 occurrence key。若复用 `buildPracticeSessionKeys` 重新计算，必须证明既有键不变；不能向题目列表塞 `PracticeQuestionSource`。
- [ ] **步骤 5：** 将手动下一题、自动跳题、批量跨组统一到一个扩展入口；即时模式按需追加，批量保留设定组大小，回看不消费队列。扩展前重新核查已斩/删除题目；无可用题时允许保存结束，不死循环。已提交题目快照不随之后编辑变化。
- [ ] **步骤 6：** 首页一击直接开始；页头显示“已答 N 题”。复用现有 ink 失败拦截与结束确认，结束动作仍经 `endPracticeSessionSavingSequentialProgress()`，确认保存成功才导航。原按范围练、考试、背题、AI、笔迹、快速编辑、答题卡与偏好入口逐项保全。
- [ ] **步骤 7：先写桌面失败回归。** 在 StudySession 的伴生对象新增 `createUnlimitedRandom(initialRefs: List<StudyQuestionRef>, mode: StudyMode, scopeLabel: String, batchSize: Int, typeScores: Map<QuestionType, Double> = defaultStudyTypeScores): StudySession`，实例新增 `appendRandomRefs(additional: List<StudyQuestionRef>): StudySession` 和只读 `unlimitedRandom: Boolean`。测试直接调用这两个新增 API，不给现有 create 塞 random/seed 参数。使用真实 `com.shiti.quiz.data.StudyQuestionRef` 与现有 withAnswer / submitAt；固定种子放在独立 owner 的 B1 队列上，C0 不迁 StudyQuestionRef。
- [ ] **步骤 8：** 工厂拒绝 EXAM 和空 initialRefs，复用真实 create 的所有字段装配后标记 unlimitedRandom。初始 refs 由 owner 从队列抽取：即时/背题按需一题，批量按当前组大小装配，避免 create 把批量组大小因只给一题而截成 1。append 仅接受未结束且未 prepareFinish 的无限会话，同步追加 refs 与 questionScores，沿用 `typeScores[type] ?: defaultStudyTypeScores.getValue(type)`；不改变已有 index/answers/results、来源、稳定 record ID 和既有分数。队列不放入 data-class copy，由单一 owner 串行消费；旧快照与重复事件不能额外抽题。
- [ ] **步骤 9：** 在 `ShitiSharedApp` 创建一次性的初始会话并明确传给 `SharedStudyPage` 的 owner；重组不重新初始化。统一 `moveTo`/自动切题入口先扩展再前进，保留 next_requires_result 和组提交规则。结束继续走 `exitPracticeHalfway` 与既有失败留页逻辑，不自动补交未答题。
- [ ] **步骤 10：** 双端回归同时覆盖跨轮不覆盖结果、两库同 ID、回看、连点、未答退出、原顺序进度、切回有限练习、批量/背题偏好和 ink/存储失败；真实 Compose UI 增加“直接开始→跨一轮→结束→重开数据库→四题记录”流程。原功能测试原样通过，命令为 `:app:testNativeDebugUnitTest :composeApp:desktopTest :app:assembleNativeDebug :desktopApp:jar`。
- [ ] **步骤 11：提交。** `git commit -m "feat: unlimited random practice (android + desktop)"`。

### 任务 B5：桌面首页一键继续顺序练习与背题

**文件：** `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/home/HomeSnapshot.kt`、`App.kt`、`study/SharedStudyPage.kt`、`study/StudySetupPanel.kt`；`apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/StudyStore.kt` 及对应测试。

- [ ] **步骤 1：先写失败回归。** 对 BANK、GROUP、ALL、FILTER 四种进度，断言一击续练到相同范围/题型/模式/位置；含带冒号范围、同名库、已删除库、越界与空池。现有 `progressMap` 为 internal，不能从 compose 跨模块调用；先增加 data 公开只读快照能力。
- [ ] **步骤 2：** 定义 continuation 数据：原 scopeKey、题型名称集合、mode 名称、nextIndex、展示名称、savedAt。bankId 仅对 BANK scope 有值；data 不依赖 compose 的 StudyMode。新增版本化 metadata 与 saveProgress 在同事务保存，旧进度键及旧 index 数据保持可读，不覆盖随机记录。
- [ ] **步骤 3：** 解析规则与真实 `studyProgressKey` 成对测试，不按 bankName 推断身份。新 metadata 按 savedAt 选最近有效项；旧进度无时间时以稳定规则展示“继续已存进度”，不能取最小 nextIndex 后宣称“上次”。
- [ ] **步骤 4：** 点击后直接按 scope/types/mode/startIndex 创建非随机会话，恢复 RECITE；不能仅调用 `onPractice(bankId)` 进入设置页。原“按范围练”保留。首页优先级沿用交互指南：可恢复考试 → 当前范围有效续练 → 直接开始 → 空库/筛选无结果；不要把全局其他库的进度冒充当前库。
- [ ] **步骤 5：** 跑 HomeSnapshotTest、StudySessionTest 与 DesktopUiFlowTest，UI 断言一次点击显示预期题目，不只断言 metadata 非空。新 metadata 缺失、损坏或 schema 更旧时受控回退，不影响打开首页。
- [ ] **步骤 6：提交。** `git commit -m "feat(desktop): resume last sequential practice"`。

## 阶段 C：共享应用层接管写入

目标：`SubmitExam` 用例成为两端交卷的唯一路径。**这是验证整套架构的样板，后续其他写入按同样方式迁。**

### 任务 C0：把学习类型迁到 `:shared:core`

**文件：** 新建 `shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/StudyRecord.kt`；修改 `apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/StudyModels.kt`。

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

- [ ] **步骤 2：** 在同一任务迁移 data、Compose、desktop、Android 适配层及测试中这三个类型的全部 import 至 `com.shiti.quiz.core.study`，原 StudyModels 删除对应定义。保留其余类型及现存 WrongEntry 兼容导出，不新增三个转发 typealias。先以 `rg -n 'com\.shiti\.quiz\.data\.(StudyRecord|StudyAnswerResult|StudyRecordSummary)\b' apps/android test` 列消费者；检查显式 import、通配 import、完全限定名与外部 runner。修改只涉及这三种共享类型，Android 原生 state 类型不在 C0 偷换。

- [ ] **步骤 3：** 运行 `.\gradlew.bat :shared:data:desktopTest :composeApp:desktopTest :desktopApp:test :app:testNativeDebugUnitTest :app:compileNativeDebugKotlin`，预期全部通过；旧 import 无残留，记录字段、默认值与 JSON 字面量兼容测试不变。统计实际迁移消费者数，不冻结过期文件计数。
- [ ] **步骤 4：提交。** `git commit -m "refactor(core): move study record models into shared core"`

### 任务 C1：定义具有原子幂等结果的交卷端口

**文件：** `shared/application` 中的端口、交卷用例、内存实现及测试。

- [ ] **步骤 1：** 先写用例测试并定义业务结果：首次提交成功并返回已保存记录；相同 ID 再次提交返回**第一次已保存的记录**；存储失败返回可重试失败且没有部分成功。重复输入故意改变 title/answers，以防实现错误返回传入对象。
- [ ] **步骤 2：** 端口以单个原子操作完成“检查已存在 → 写记录及错题 → 清除对应草稿 → 返回结果”。禁止在用例层先 hasRecord 再写；存在判断和结果读取必须与写入在同一事务边界内。端口签名只出现 core/应用层业务类型，不出现 SQLDelight、Context、数据库句柄。
- [ ] **步骤 3：** 结果应能区分 Saved、AlreadySaved 和 StorageFailure；Saved/AlreadySaved 均携带真正持久化的记录。草稿定位沿用现有持久化键；若需要 session identity，明确写入前的匹配检查，禁止误删另一个新会话草稿。没有匹配草稿不应删除无关草稿。
- [ ] **步骤 4：** 用例把端口异常转换成可重试失败；端口实现也不得在事务未提交时报告成功。内存假实现要覆盖失败分支和重复输入差异，不能只在成功路径返回传入值。运行 `:shared:application:desktopTest`；文件、方法与依赖编译通过后再引用到后续任务。

**本任务的完整新增代码与固定夹具。** 下列内容是实施时的目标代码，须按上述红灯→实现→绿灯步骤编译运行，本轮文档复核未运行这些测试。

前提：C0 已把 StudyRecord / StudyAnswerResult 移到 `com.shiti.quiz.core.study`，保持字段不变。以下新增契约独立于 data，生产实现由 C2 提供；它取代原方案的 `hasRecord + Boolean settleExam` 两步接口。

### 文件：`shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/ExamSettlementResult.kt`

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord

public sealed class ExamSettlementResult {
    public data class Saved(val record: StudyRecord) : ExamSettlementResult()
    public data class AlreadySaved(val record: StudyRecord) : ExamSettlementResult()
    public object StorageFailure : ExamSettlementResult()
}
```

### 文件：`shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/ports/StudyRepositoryPort.kt`

```kotlin
package com.shiti.quiz.application.ports

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.core.study.StudyRecord

public interface StudyRepositoryPort {
    /**
     * 原子地检查记录 ID，写记录及错题变化，并清除指定的考试草稿。
     * 已存在时不重复更新状态，返回首次落盘的完整记录。
     * null 表示不删除草稿；非 null 的键必须属于调用方正在提交的会话。
     * 只有事务提交后才能返回 Saved；失败不得留下任何部分写入。
     */
    public fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult
}
```

### 文件：`shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/SubmitExam.kt`

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

public class SubmitExam(private val repository: StudyRepositoryPort) {
    public operator fun invoke(record: StudyRecord, draftKey: String?): ExamSettlementResult {
        require(record.id.isNotBlank()) { "考试记录 ID 不能为空。" }
        require(draftKey == null || draftKey.isNotBlank()) { "草稿键不能为空字符串。" }
        return try {
            repository.settleExam(record, draftKey)
        } catch (_: Exception) {
            ExamSettlementResult.StorageFailure
        }
    }
}
```

异常兜底只捕获 Exception，不吞掉 JVM Error。这个同步用例目前没有协程挂起点；将来改为 suspend 时须单独保留 CancellationException 的取消语义。输入校验在 try 外，调用错误不伪装成存储故障。

### 文件：`shared/application/src/desktopTest/kotlin/com/shiti/quiz/application/InMemoryStudyRepository.kt`

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

/** 只验证应用层原子性与幂等契约，不替代 StudyStore 的完整错题规则测试。 */
internal class InMemoryStudyRepository : StudyRepositoryPort {
    internal enum class FailurePoint {
        BEFORE_WRITE,
        AFTER_WRONG_UPDATES,
        AFTER_RECORD_WRITE,
        AFTER_DRAFT_DELETE
    }

    private val lock = Any()
    private var records = linkedMapOf<String, StudyRecord>()
    private var wrongCounts = linkedMapOf<Pair<String, String>, Int>()
    private var drafts = linkedMapOf<String, String>()
    var failOnceAt: FailurePoint? = null

    fun putDraft(key: String, value: String) = synchronized(lock) {
        drafts[key] = value
    }

    fun draft(key: String): String? = synchronized(lock) { drafts[key] }
    fun record(id: String): StudyRecord? = synchronized(lock) { records[id] }
    fun recordCount(): Int = synchronized(lock) { records.size }
    fun wrongCount(bankId: String, questionId: String): Int = synchronized(lock) {
        wrongCounts[bankId to questionId] ?: 0
    }

    override fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult =
        synchronized(lock) {
            records[record.id]?.let { return@synchronized ExamSettlementResult.AlreadySaved(it) }
            val failure = failOnceAt
            failOnceAt = null
            fun failIf(point: FailurePoint) {
                if (failure == point) error("注入事务失败：$point")
            }
            failIf(FailurePoint.BEFORE_WRITE)

            val nextRecords = LinkedHashMap(records)
            val nextWrong = LinkedHashMap(wrongCounts)
            val nextDrafts = LinkedHashMap(drafts)
            record.questionResults.filter { it.autoScored && !it.correct }.forEach { answer ->
                val bankId = answer.sourceBankId ?: record.bankId
                if (bankId != null) {
                    val key = bankId to answer.question.id
                    nextWrong[key] = (nextWrong[key] ?: 0) + 1
                }
            }
            failIf(FailurePoint.AFTER_WRONG_UPDATES)
            nextRecords[record.id] = record
            failIf(FailurePoint.AFTER_RECORD_WRITE)
            if (draftKey != null) nextDrafts.remove(draftKey)
            failIf(FailurePoint.AFTER_DRAFT_DELETE)

            records = nextRecords
            wrongCounts = nextWrong
            drafts = nextDrafts
            ExamSettlementResult.Saved(record)
        }
}
```

### 文件：`shared/application/src/desktopTest/kotlin/com/shiti/quiz/application/SubmitExamTest.kt`

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SubmitExamTest {
    private fun record(id: String = "exam-1"): StudyRecord {
        val question = Question(
            id = "q1",
            type = QuestionType.SINGLE,
            question = "题目",
            answer = listOf("A")
        )
        return StudyRecord(
            id = id,
            bankId = "bank",
            source = "考试",
            title = "首次答卷",
            timestamp = 100L,
            total = 1,
            correct = 0,
            questionResults = listOf(StudyAnswerResult(
                question = question,
                userAnswer = listOf("B"),
                correct = false,
                answerText = "B",
                sourceBankId = "bank"
            ))
        )
    }

    @Test
    fun savesOnceAndDeletesOnlyTheSpecifiedDraft() {
        val repository = InMemoryStudyRepository()
        repository.putDraft("exam_session_draft", "原草稿")
        repository.putDraft("other_draft", "另一个草稿")
        val first = record()

        assertEquals(ExamSettlementResult.Saved(first),
            SubmitExam(repository)(first, "exam_session_draft"))

        assertEquals(first, repository.record(first.id))
        assertEquals(1, repository.recordCount())
        assertEquals(1, repository.wrongCount("bank", "q1"))
        assertNull(repository.draft("exam_session_draft"))
        assertEquals("另一个草稿", repository.draft("other_draft"))
    }

    @Test
    fun duplicateDifferentPayloadReturnsTheFirstStoredRecord() {
        val repository = InMemoryStudyRepository()
        val submit = SubmitExam(repository)
        val first = record()
        assertEquals(ExamSettlementResult.Saved(first), submit(first, null))
        val changed = first.copy(title = "不能覆盖的重试", timestamp = 999L,
            questionResults = emptyList())

        assertEquals(ExamSettlementResult.AlreadySaved(first), submit(changed, null))
        assertEquals(first, repository.record(first.id))
        assertEquals(1, repository.recordCount())
        assertEquals(1, repository.wrongCount("bank", "q1"))
    }

    @Test
    fun everyFailurePointRollsBackAndRetryCommitsOnlyOnce() {
        InMemoryStudyRepository.FailurePoint.values().forEach { point ->
            val repository = InMemoryStudyRepository()
            val submit = SubmitExam(repository)
            val first = record()
            repository.putDraft("exam_session_draft", "未交卷答案")
            repository.failOnceAt = point

            assertEquals(ExamSettlementResult.StorageFailure,
                submit(first, "exam_session_draft"), point.name)
            assertNull(repository.record(first.id), point.name)
            assertEquals(0, repository.wrongCount("bank", "q1"), point.name)
            assertEquals("未交卷答案", repository.draft("exam_session_draft"), point.name)

            assertEquals(ExamSettlementResult.Saved(first), submit(first, "exam_session_draft"))
            assertEquals(ExamSettlementResult.AlreadySaved(first), submit(first, "exam_session_draft"))
            assertEquals(1, repository.recordCount(), point.name)
            assertEquals(1, repository.wrongCount("bank", "q1"), point.name)
            assertNull(repository.draft("exam_session_draft"), point.name)
        }
    }

    @Test
    fun unexpectedRepositoryExceptionBecomesRetryableStorageFailure() {
        val repository = object : StudyRepositoryPort {
            override fun settleExam(record: StudyRecord, draftKey: String?): ExamSettlementResult {
                throw IllegalStateException("驱动不可用")
            }
        }
        assertEquals(ExamSettlementResult.StorageFailure, SubmitExam(repository)(record(), null))
    }

    @Test
    fun invalidIdRemainsACallerError() {
        val submit = SubmitExam(InMemoryStudyRepository())
        assertFailsWith<IllegalArgumentException> { submit(record(id = " "), null) }
    }
}
```

C2 必须另用真实 SQLite 跑 before-write、after-write、提交失败与重开数据库测试；内存假实现中的暂存副本只是用例契约夹具，不能拿来证明生产数据库已经原子提交。C3 的 Result 分支引用统一为 `ExamSettlementResult.Saved` / `AlreadySaved` / `StorageFailure`，不继续保留旧的 SubmitExam.Result 类型名。

- [ ] **步骤 5：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "feat(application): define SubmitExam use case and port"`。

### 任务 C2：SQLDelight 原子交卷实现

**文件：** `shared/data/build.gradle.kts`、`StudyStore.kt`、新增 `SqlStudyRepository.kt` 及测试。

- [ ] **步骤 1：** data 依赖 application，实现 C1 的原子结果端口。先添加 data 层失败测试：首次写入、重复不同内容、事务写记录后抛异常、更新错题后抛异常、草稿清理后提交前抛异常。每个失败均断言记录/错题/草稿完整回滚；重试只新增一条记录且错题次数只更新一次。
- [ ] **步骤 2：** 草稿夹具使用现有 `database.learningStateQueries.insertLearningDraft` / `selectLearningDraft`，与生产 `learning_draft` 同表，实际主键为 `exam_session_draft`。可插入另一个主键作隔离对照。不得借 `SettingsStore.set("exam_draft", ...)` 伪造草稿；`SettingsStore.value(..., null)` 也不符合现有签名。
- [ ] **步骤 3：** 从 `StudyStore.settleExam` 提取既有错题更新规则，保留原来的 autoScored、来源题库、timestamp、次数与评分语义。事务内检查重复并读取首次记录；非重复时执行错题变化、记录插入、草稿删除。现有 StudyStore 的 Boolean 方法按旧契约委托新实现，重复仍可映射为 false，以免改变未迁调用方。
- [ ] **步骤 4：** 事务执行器需要同时满足桌面本地事务和 Android 串行写入器。使用当前 SQLDelight API 的 `database.transaction { body() }`，不能写 `database.transaction(body)`。事务内赋值不能直接作为提交证明；只有执行器正常返回、提交成功后才能发布 Saved。若执行器返回 Result，必须检查 null/失败，不能丢弃后当 Unit。
- [ ] **步骤 5：** 运行 `:shared:application:desktopTest :shared:data:desktopTest`。记录新增用例与原有考试/错题回归的对应关系，只有完整回滚和首次结果不被替换都证实后才能进入 C3。

- [ ] **步骤 6：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "feat(data): settle exam with draft in one transaction"`。

### 任务 C3：Android 交卷接入用例并保留串行、故障注入与快照一致性

**文件：** `AndroidQuizStorage.kt`、`QuizRepository.kt`、`StudySessionHost.kt`、`StudySessionController.kt` 与现存持久化测试。

- [ ] **步骤 1：** 先读并保留当前 `QuizRepositoryExamPersistenceTest`，尤其 `settlementRemovesTheDraftAtomicallyAndFailedWritesRemainRestartable`。它通过 `afterWriteForTesting` 在事务内观察记录、错题、草稿并注入异常，已断言三项原子回滚和重启恢复；不得删减或弱化。`OneFailedWriteContext` 当前直接安装 before/after 写入钩子，不是 Context 自带的任意数据库拦截。
- [ ] **步骤 2：** 为新事务入口先添加 storage 级回归，覆盖 pendingContent/pendingSettings 排空、排空失败、before hook 失败、所有业务写入后 after hook 失败、实际提交失败、成功后 contentRevision 失效、关闭存储后的拒绝。新入口的具体签名随 C2 执行器适配，但语义必须与现存 commitContent 一致：单写入线程；flush 失败不得开始事务；before/after 钩子位于同一实际数据库事务内；异常完整传播；成功提交后更新 contentRevision，失败不更新。不得给吞掉错误的 Result 适配器。
- [ ] **步骤 3：** 保留现有测试钩子的三键观测协议：`study_records`、`wrong_book`、`exam_session_draft`，草稿删除仍以 null 表达；回调应对应真实变化，不能提供虚假 Map 让测试误认为落盘。若条目写入接口不再自然生成该观测对象，应显式设计真实的事务变更描述或调整测试挂点，但保留三项真实写入的事务内观察、提交前故障与回滚断言，不能绕过原故障注入。
- [ ] **步骤 4：** 将用例注入现有 StudySessionHost，避免 controller 静态依赖 QuizRepository；Android 适配器只负责装配业务记录与存储事务。只有 Saved / AlreadySaved 才更新内存记录、错题、completedExamRecordId、examFinished；StorageFailure 保留原答案/稳定 record ID、允许重试。类型转换要保留当前 Android 独有字段；不能未经断言便把 Android StudyRecord 当 shared StudyRecord。
- [ ] **步骤 5：** **停止点 3/3。** 在改实现前添加可重复触发旧快照的测试：用 latch/现有测试钩子控制已捕获的学习快照、交卷事务和后续内容保存的顺序；成功交卷后不仅改设置，还走真实内容写入路径并重启。断言新记录、错题、草稿清理及后续内容改动均保留。另加普通“交卷后立即改设置再重启”回归，当前设置签名为 `setDarkThemeEnabled(context, true)`，并断言 `flushPersistence()` 为 true。只改设置不足以证明旧学习快照覆盖路径被触发。
- [ ] **步骤 6：** 上述测试若失败，停止推进 C4，先修串行/缓存修订与失败传播。原考试持久化全套须原样通过，检查 `droppedWrites == 1`、after-write 的异常确实发生、重启后答案仍可交卷、错题次数只更新一次；不能仅检查最终 pass。运行 data、application、Android storage、全部 `*QuizRepositoryExam*` 和相关设置/快照测试。

- [ ] **步骤 7：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "refactor(android): route exam settlement through use case"`。

### 任务 C4：桌面考试结算使用同一用例并保持练习退出行为

**文件：** compose 宿主装配、`SharedStudyPage.kt` 及 `StudySessionTest` / `StudyCloseFailureUiTest`。

- [ ] **步骤 1：** 从宿主向页面注入 C1 的用例/端口，页面不新建 SqlStudyRepository、不新增数据库依赖，以便后续 E3 的页面边界门禁能通过。
- [ ] **步骤 2：** 只替换 `settle` 中考试模式的结算分支；练习逐题提交、saveRecord、背题、笔迹 flush、关闭失败重试和进度保存保留。业务成功与重复成功映射为 session.settle 的成功；失败保留 prepareFinish 后的锁定答案并显示当前重试入口，不提前关闭。
- [ ] **步骤 3：** 增加 UI/会话回归：存储首次失败时仍停留答卷且答案未丢；重试成功后关闭；重复不同 payload 不覆盖首次记录；超时重试只记一次错题；普通练习结束未受影响。继续执行现有 StudySessionTest 与 StudyCloseFailureUiTest，不以数据层成功替代页面行为验收。
- [ ] **步骤 4：** 运行 application/data/Compose/desktop 测试与 desktop 编译；检查页面没有新增 QuizDatabase / SqlStudyRepository import。记录实际通过数与跳过数，不把未执行的人工验收勾成完成。

- [ ] **步骤 5：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "refactor(desktop): route exam settlement through use case"`。

## 阶段 D：只读查询契约与宿主装配

目标：两端记录详情读取走同一个应用查询契约；列表、删除等尚未迁移的路径保持现状并列出债务，不宣称一个记录查询任务已消除整个页面的数据库依赖。

### 任务 D1：通过查询契约按 ID 读取学习记录

**文件：** 新建 `apps/android/shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/StudyQueries.kt` 与 `apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/SqlStudyQueries.kt`；修改 `NormalizedStudyState.kt`、`StudyStore.kt`、`LearningState.sq` 与 data 查询测试。

- [ ] **步骤 1：** application 只引用 C0 后的 core 类型，定义只读契约；生产 SQL 实现留在 data：

```kotlin
package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord

fun interface StudyQueries {
    fun recordById(id: String): StudyRecord?
}

class GetStudyRecord(private val queries: StudyQueries) {
    operator fun invoke(id: String): StudyRecord? = queries.recordById(id)
}
```

- [ ] **步骤 2：先写失败测试。** 正常单条、不存在、删除后、仅 legacy_state 尚未开过列表、opaque 损坏分区、缺旧可选字段和大历史列表分别覆盖；以记录解码次数证明确为单条读取。
- [ ] **步骤 3：** `NormalizedStudyState` 先沿用 `records()` 的 legacy migration 与 opaque 校验，再用 state_key + entry_id 读取单个 payload，以现有 codec 解码，保留默认值。经 `StudyStore.recordById` 公开，SqlStudyQueries 委托该能力，不绕过初始化直接查表。该单记录能力也供 C1/C2 返回已落盘首次结果；D1 将其优化为单条查询，不改变 C 阶段业务结果。
- [ ] **步骤 4：** 运行 application/data 全量测试、迁移校验与 Android 存量记录回归。旧库只在副本验证；不更改旧格式 payload 与键。
- [ ] **步骤 5：提交。** `git commit -m "feat(data): single-record query by id"`。

### 任务 D2：双端记录详情通过宿主注入只读查询

**文件：** Android `RecordDetailScreen.kt`、`MainActivity.kt`、`AndroidQuizStorage.kt`；Compose `records/RecordsWorkspace.kt`、`App.kt` 与桌面 `Main.kt`；新增共享/原生记录适配测试。

- [ ] **步骤 1：** Android 继续使用 `state.StudyRecord` / `StudyQuestionResult` 展示，不把它们当成共享 core 类型。复用 C3 双向适配器逐字段映射，覆盖 nullable 分数、来源、主观自评、duration/start、子题答案；不采用 JSON 序列化往返。
- [ ] **步骤 2：** Android 存储层暴露生产只读能力并协调 pending writes，宿主构造 GetStudyRecord 后适配成原生 reader。MainActivity/UI 不读 `databaseForTesting`，页面不构造 SqlStudyQueries。桌面 Main/App 同样装配一次查询并注入。
- [ ] **步骤 3：** 保留加载失败、不存在、重试、删除后刷新、错题筛选、重练及统计语义，双端用同一份旧记录对照字段与结果。列表和其他仍未迁页面保持当前行为，不宣称本任务已消除全部 UI 数据层依赖。
- [ ] **步骤 4：** 跑 Android 单测、Compose/desktop 全套与双端编译；按 P5 真实旧库副本核查一条记录，缺样本时该人工项不勾选。
- [ ] **步骤 5：提交。** `git commit -m "refactor: read study record detail through query contract"`。

## 阶段 E：收口与退役

目标：删除已被用例完全取代的两个方法，审计未引用代码，构建检查防止回潮。

### 任务 E1：审计重构后的消费者与兼容边界

**文件：** 无预定产品改动；只读审计结果写入 `.reports/drafts/refactor-validation/`。

- [ ] **步骤 1：** 以 P4 固定基线列新增/删除公开声明，再用 rg、编译与消费者清单逐项核查。正则仅为辅助，补看 data class、泛型、扩展函数、反射与外部 parser runner，不能把“只命中定义”自动判作可删。
- [ ] **步骤 2：** C0 新迁的三个记录类型应已完成 import 迁移，旧 data 包不留新引入别名；现存 WrongEntry 兼容导出不在本任务清理范围。application 的新增类型不得导入 data。
- [ ] **步骤 3：** 搜索 `persistExamSettlement`，确认 C3 后已无业务调用，剩余仅为 Host 声明、适配实现和旧私有实现后进入 E2。发现其他调用先迁消费者，不按过期行号直接删除。
- [ ] **步骤 4：** R1 入口对照、R3 字面量兼容、R4 测试行为映射随审计保存。无代码改动不单独提交；有证据的必要修复归入对应任务再验证，不顺手删功能。

### 任务 E2：删除已被共享用例替代的旧结算路径

**文件：** `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt` 与 `StudySessionHost.kt`。

- [ ] **步骤 1：** 按 E1 真实引用结果删除旧 Host 声明、匿名实现和私有 `persistExamSettlement`，确认入口已接 C1 用例且无悬空调用。
- [ ] **步骤 2：** 本任务不收紧五个 mutableStateList 集合。它们是 val，`private set` 无法阻止集合写入；完整封装需枚举 Host/控制器/测试写入者，另列后续任务。保留现有测试装配，不能用 `resetForTesting()` 替代 `clear()`，因为 reset 还会重置注入时钟、关闭存储与清其他状态。
- [ ] **步骤 3：** 跑原 ExamTest、ExamPersistenceTest、StudyBoundaryTest 和全量矩阵；确认超时测试仍使用测试时钟、失败重试与事务钩子仍被触发。删除实现不等于删除测试。
- [ ] **步骤 4：提交。** `git commit -m "refactor(android): remove exam settlement superseded by use case"`。

### 任务 E3：加入本轮试点的依赖边界门禁

**文件：** 新建 `scripts/changed-files.ps1`、`scripts/check-boundaries.ps1`；修改 `.github/workflows/android-quality.yml`。

本轮只承诺：`core` 不反向依赖应用/数据/解析模块；`application` 不依赖 SQLDelight 或 `data`；`data` 实现应用端口；UI 已有数据库直接依赖不增加。未迁移页面的存量依赖不在本轮宣称全部消除。门禁使用固定比较基线；默认 `origin/main`，实际实施传 P4 的固定 SHA，PR CI 传 `github.event.pull_request.base.sha`。找不到基线或 merge-base 时失败，不回退到 `HEAD~1`。

- [ ] **步骤 1：** 新建共享只读工具 `scripts/changed-files.ps1`：

```powershell
function Invoke-PlanGit {
    param([string]$Root, [string[]]$Arguments)
    $output = @(& git -C $Root -c core.quotepath=false @Arguments)
    $code = $LASTEXITCODE
    if ($code -ne 0) { throw "git $($Arguments[0]) 失败，退出码 $code" }
    return $output
}

function Resolve-PlanBase {
    param([string]$Root, [string]$BaseRef = 'origin/main')
    if ([string]::IsNullOrWhiteSpace($BaseRef)) { throw '比较基线不能为空。' }
    $commit = @(Invoke-PlanGit $Root @('rev-parse', '--verify', '--end-of-options', "$BaseRef^{commit}"))
    $base = @(Invoke-PlanGit $Root @('merge-base', $commit[0], 'HEAD'))
    if ($base.Count -ne 1 -or $base[0] -notmatch '^[0-9a-f]{40,64}$') {
        throw 'merge-base 未返回唯一有效提交，停止门禁。'
    }
    return [string]$base[0]
}

function Get-PlanChangedFiles {
    param([string]$Root, [string]$BaseRef = 'origin/main', [switch]$AddedOnly)
    $base = Resolve-PlanBase -Root $Root -BaseRef $BaseRef
    $filter = if ($AddedOnly) { 'A' } else { 'ACDMRTUXB' }
    $paths = [System.Collections.Generic.List[string]]::new()
    foreach ($cached in @($false, $true)) {
        $argsForGit = @('diff', '--name-only', '-z', '--find-renames', "--diff-filter=$filter")
        if ($cached) { $argsForGit += '--cached' }
        $argsForGit += @($base, '--')
        $raw = (Invoke-PlanGit $Root $argsForGit) -join "`n"
        foreach ($path in $raw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries)) { $paths.Add($path) }
    }
    $untrackedRaw = (Invoke-PlanGit $Root @('ls-files', '--others', '--exclude-standard', '-z')) -join "`n"
    $untracked = @($untrackedRaw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries))
    # 已跟踪 rename 由 -M 排除在 A 外；额外识别“旧文件删除、新路径未跟踪”的纯移动。
    $deletedBlobs = @{}
    if ($AddedOnly -and $untracked.Count) {
        $deleted = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
        foreach ($cached in @($false, $true)) {
            $deleteArgs = @('diff', '--name-only', '-z', '--find-renames', '--diff-filter=D')
            if ($cached) { $deleteArgs += '--cached' }
            $deleteArgs += @($base, '--')
            $raw = (Invoke-PlanGit $Root $deleteArgs) -join "`n"
            foreach ($path in $raw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries)) { [void]$deleted.Add($path) }
        }
        foreach ($path in $deleted) {
            $hash = [string](@(Invoke-PlanGit $Root @('rev-parse', '--verify', "${base}:$path"))[0])
            if (-not $deletedBlobs.ContainsKey($hash)) { $deletedBlobs[$hash] = 0 }
            $deletedBlobs[$hash]++
        }
    }
    foreach ($path in $untracked) {
        if ($AddedOnly -and $deletedBlobs.Count) {
            $hash = [string](@(Invoke-PlanGit $Root @('hash-object', "--path=$path", '--', $path))[0])
            if ($deletedBlobs.ContainsKey($hash) -and $deletedBlobs[$hash] -gt 0) {
                $deletedBlobs[$hash]--
                continue
            }
        }
        $paths.Add($path)
    }
    return @($paths | Sort-Object -Unique)
}
```

`diff <base>` 覆盖当前工作树，`diff --cached <base>` 额外覆盖暂存候选，`ls-files --others --exclude-standard` 覆盖未跟踪源码。路径使用 NUL 分隔，不能按空格拆分。`AddedOnly` 使用 Git 的 `--diff-filter=A`，已识别的 rename 不算新增；未跟踪路径若与基线中被删除文件的 Git blob 完全一致，也按纯移动处理。仅凭文件名相似不做豁免。

- [ ] **步骤 2：** 新建 `scripts/check-boundaries.ps1`：

```powershell
param([string]$BaseRef = 'origin/main')
$ErrorActionPreference = 'Stop'
if (-not $PSBoundParameters.ContainsKey('BaseRef') -and $env:SHITI_BASE_REF) { $BaseRef = $env:SHITI_BASE_REF }
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'changed-files.ps1')
$base = Resolve-PlanBase $root $BaseRef
$violations = [System.Collections.Generic.List[string]]::new()
$changed = @(Get-PlanChangedFiles $root $base)
$added = @(Get-PlanChangedFiles $root $base -AddedOnly)
$stagedRaw = (Invoke-PlanGit $root @('diff', '--cached', '--name-only', '-z', '--find-renames', $base, '--')) -join "`n"
$staged = @($stagedRaw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries))

function Get-FullPath([string]$Path) {
    if ([IO.Path]::IsPathRooted($Path)) { return [IO.Path]::GetFullPath($Path) }
    return [IO.Path]::GetFullPath((Join-Path $root $Path))
}
function Get-Versions([string]$RelativePath) {
    $full = Get-FullPath $RelativePath
    if (Test-Path -LiteralPath $full -PathType Leaf) {
        $lines = @(Get-Content -LiteralPath $full)
        [pscustomobject]@{ Source = '工作树'; Text = $lines -join "`n"; LineCount = $lines.Count }
    }
    if ($RelativePath -in $staged) {
        $present = (Invoke-PlanGit $root @('ls-files', '-z', '--', ":(literal)$RelativePath")) -join "`n"
        if ($present) {
            $lines = @(Invoke-PlanGit $root @('show', ":$RelativePath"))
            [pscustomobject]@{ Source = '暂存'; Text = $lines -join "`n"; LineCount = $lines.Count }
        }
    }
}
function Assert-Build([string]$RelativePath, [string]$Required, [string]$Forbidden) {
    $versions = @(Get-Versions $RelativePath)
    if (-not (Test-Path -LiteralPath (Get-FullPath $RelativePath) -PathType Leaf)) {
        $violations.Add("缺少构建文件：$RelativePath")
    }
    foreach ($version in $versions) {
        if ($Required -and $version.Text -notmatch $Required) { $violations.Add("$RelativePath [$($version.Source)] 缺少 $Required") }
        if ($Forbidden -and $version.Text -match $Forbidden) { $violations.Add("$RelativePath [$($version.Source)] 违反 $Forbidden") }
    }
}

Assert-Build 'apps/android/shared/core/build.gradle.kts' '' 'pdfbox|kxml|shared:(data|importer|application)'
Assert-Build 'apps/android/shared/application/build.gradle.kts' '' 'sqldelight|shared:data'
Assert-Build 'apps/android/shared/data/build.gradle.kts' 'project\(\s*":shared:application"\s*\)' ''
$kmpModules = @('shared/core', 'shared/data', 'shared/ai', 'shared/cloud', 'shared/application', 'shared/importer', 'composeApp')
foreach ($module in $kmpModules) {
    Assert-Build "apps/android/$module/build.gradle.kts" 'shiti\.kmp\.library' 'androidTarget\(\)|jvm\("desktop"\)|compileSdk\s*='
}
# 覆盖真实应用、桌面 JVM、KMP 和 included build，不能把桌面 JVM 当 KMP。
$coordinate = '"[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[0-9][^"]*"'
$buildFiles = @(Get-ChildItem -LiteralPath (Get-FullPath 'apps/android') -Filter build.gradle.kts -Recurse -File |
    Where-Object { $_.FullName -notmatch '[/\\](build|\.gradle|\.gradle-project-cache)[/\\]' })
foreach ($file in $buildFiles) {
    $relative = [IO.Path]::GetRelativePath($root, $file.FullName).Replace('\', '/')
    foreach ($version in @(Get-Versions $relative)) {
        if ($version.Text -match $coordinate) { $violations.Add("$relative [$($version.Source)] 含硬编码第三方版本坐标") }
    }
}

$applicationFiles = @(Get-ChildItem -LiteralPath (Get-FullPath 'apps/android/shared/application/src') -Filter *.kt -Recurse -File |
    ForEach-Object { [IO.Path]::GetRelativePath($root, $_.FullName).Replace('\', '/') })
$applicationFiles += @($changed | Where-Object { $_ -match '^apps/android/shared/application/src/.+\.kt$' })
foreach ($relative in @($applicationFiles | Sort-Object -Unique)) {
    foreach ($version in @(Get-Versions $relative)) {
        if ($version.Text -match '(?m)^\s*import\s+(com\.shiti\.quiz\.data(?:\.|$)|app\.cash\.sqldelight(?:\.|$))') {
            $violations.Add("$relative [$($version.Source)] 的 application 导入数据实现或 SQLDelight")
        }
    }
}

# 本轮只禁止 UI 数据库直接依赖增长；按基线逐文件、逐敏感符号比较。
$directDbSymbols = @('QuizDatabase', 'QuestionBankStore', 'StudyStore', 'CanonicalStateStore', 'SqlStudyRepository', 'SqlStudyQueries', 'DatabaseFactory', 'AndroidQuizStorage', 'AndroidDatabaseDriverFactory', 'DesktopDatabaseDriverFactory')
$uiPattern = '^apps/android/(app/src/native/java/com/shiti/quiz/ui/|composeApp/src/(jvmAndAndroidMain|androidMain|desktopMain)/)'
foreach ($relative in @($changed | Where-Object { $_ -match $uiPattern -and $_ -match '\.kt$' })) {
    if ($relative -eq 'apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt') { continue }
    $basePath = (Invoke-PlanGit $root @('ls-tree', '--name-only', '-z', $base, '--', ":(literal)$relative")) -join "`n"
    $oldText = if ($basePath) { (Invoke-PlanGit $root @('show', "${base}:$relative")) -join "`n" } else { '' }
    foreach ($version in @(Get-Versions $relative)) {
        foreach ($symbol in $directDbSymbols) {
            $pattern = '\b' + [regex]::Escape($symbol) + '\b'
            if ([regex]::Matches($version.Text, $pattern).Count -gt [regex]::Matches($oldText, $pattern).Count) {
                $violations.Add("$relative [$($version.Source)] 增加 $symbol 直接依赖，请改传应用端口")
            }
        }
        $sqlPattern = 'app\.cash\.sqldelight\b|com\.shiti\.quiz\.data\.\*'
        if ([regex]::Matches($version.Text, $sqlPattern).Count -gt [regex]::Matches($oldText, $sqlPattern).Count) {
            $violations.Add("$relative [$($version.Source)] 新增 SQLDelight/数据实现通配导入")
        }
    }
}
foreach ($relative in @($added | Where-Object { $_ -match '\.kt$' })) {
    foreach ($version in @(Get-Versions $relative)) {
        if ($version.LineCount -gt 400) { $violations.Add("$relative [$($version.Source)] 超过 400 行，请按职责拆分") }
    }
}
if ($violations.Count) {
    $violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($violations.Count) 项边界违规"
}
Write-Host '边界检查通过'
```

`App.kt` 作为现有双端共享装配入口明确豁免，宿主 `MainActivity/Main.kt` 不在页面扫描目录内。其余旧页面的数据库类型使用次数不能增长；现有用法允许在后续独立任务继续迁移。本规则按已知类型和导入做静态防退化检查，不能替代依赖图与代码评审；改名绕过、别名扩张或新增数据库包装类型同样不能通过评审。移动含数据库依赖的旧页面时要同时改为端口，不能利用换文件名扩大豁免。

- [ ] **步骤 3：** 修改现有 `shared-and-desktop-tests` job 的 checkout 为 `fetch-depth: 0`，再追加以下步骤。不要再加入第二个 checkout 覆盖原工作区：

```yaml
      - name: Check pilot dependency boundaries
        shell: pwsh
        working-directory: shiti
        env:
          SHITI_BASE_REF: ${{ github.event.pull_request.base.sha || github.event.before }}
        run: ./scripts/check-boundaries.ps1
```

PR 使用明确 base SHA；普通 push 使用 `before`。新建分支/初始推送的 `before` 为全零时，调用方必须指定已存在且有共同祖先的固定基线，否则门禁按设计失败，不静默放过。

- [ ] **步骤 4：** 在草稿 Git 夹具中检查：基线 ref 不存在会失败；仅改工作树、仅暂存、新建未跟踪 `.kt` 均被计算；中文/带空格文件名不拆散；纯 rename 不触发新增文件行数；基线存在的 UI 数据库用法不误报、新增用法失败；新增 401 行 `.kt` 失败。脚本不得修改夹具索引或源文件。最后执行 `$base = (Get-Content '.reports/drafts/refactor-baseline/baseline-sha.txt' -Raw).Trim(); pwsh -File scripts/check-boundaries.ps1 -BaseRef $base`，预期输出 `边界检查通过`。
- [ ] **步骤 5：提交。** 仅在实际实施获授权后，精确暂存本任务文件，提交 `ci: add pilot dependency boundary gates`。

---

## 阶段 F：可维护性

目标：半年后回到这个仓库，十分钟内能找到"改交卷逻辑该去哪个文件"，改坏了本地一条命令就能发现。**本阶段不改业务代码。** 放在重构之后，是因为文档要描述的是重构后的结构，提前写会立刻过期。

当前基线（`rg` 核实）：

- 多个测试文件重复普通内存库装配；同时存在 counting、transaction、corruption 等专用驱动，F2 按真实 helper 清单分类迁移，不要求它们全归一。
- `docs/universal/架构说明.md` 的"后续迁移顺序"是上一轮 KMP 搭骨架的内容，与本轮不一致，会误导。
- `CONTRIBUTING.md` 的"参与开发"还在讲"Web 相关改动放在 Web 目录"，而 Web 已不是构建目标。
- 没有 PR 模板；提交标题风格混杂（`feat(android):`、`chore: 发布`、无前缀的中文句子）。
- `test/` 下有 6 个子目录，没有一处说明各自的用途和哪些是历史遗留。
- 根目录 15 个 `.log` 和 1 个 `.apk`（已被 `.gitignore` 忽略，仅本地杂乱）。

### 任务 F1：共享测试源码夹具，保持测试产物隔离

**文件：** 新建 `apps/android/shared/data/src/desktopTestFixtures/kotlin/com/shiti/quiz/data/testing/TestDatabase.kt` 与 `TestQuestions.kt`；修改 data、composeApp、desktopApp 的测试源集配置。**不创建新的生产模块，不发布 testFixtures 变体。**

- [ ] **步骤 1：先跨模块验证。** 同一物理目录只编译到各消费者的测试中：

data 的 `kotlin.sourceSets`：

```kotlin
getByName("desktopTest") {
    kotlin.srcDir("src/desktopTestFixtures/kotlin")
    dependencies { implementation(libs.sqldelight.sqlite.driver) }
}
```

composeApp 的 `kotlin.sourceSets`：

```kotlin
getByName("desktopTest") {
    kotlin.srcDir("../shared/data/src/desktopTestFixtures/kotlin")
    dependencies { implementation(libs.sqldelight.sqlite.driver) }
}
```

desktopApp 为 Kotlin/JVM，使用其现有 `kotlin` 与顶层测试依赖块：

```kotlin
kotlin {
    sourceSets.getByName("test").kotlin.srcDir("../shared/data/src/desktopTestFixtures/kotlin")
}
dependencies { testImplementation(libs.sqldelight.sqlite.driver) }
```

上述分别追加到三个模块，保留现有配置；夹具仅访问公开生产 API。

- [ ] **步骤 2：停止点 2/3。** 临时 FixtureProbe 要被 data、composeApp、desktopApp 各一个测试引用并分别编译/执行，且 production jar 中无 testing 包。任一消费者不可见或测试类泄入主包，停止 F2 并修测试源路径/依赖，不将夹具塞到 desktopMain。探针是本任务新建的临时源码，验过后在同任务移除引用及探针。
- [ ] **步骤 3：** TestDatabase 同时提供 database、catalog、study、settings；泛型 helper 返回 block 的结果，schema 创建及测试异常均在 finally 关闭 driver。落盘夹具只在 F7 配置的草稿临时根建新目录，保留失败现场，方案不授权递归清理任何既有目录：

```kotlin
package com.shiti.quiz.data.testing

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.SettingsStore
import com.shiti.quiz.data.StudyStore
import java.io.File
import java.nio.file.Files

class TestDatabase(val database: QuizDatabase) {
    val catalog = QuestionBankStore(database)
    val study = StudyStore(database)
    val settings = SettingsStore(database)
}

fun <T> withDatabase(block: (TestDatabase) -> T): T {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    return try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)))
    } finally { driver.close() }
}

fun <T> withDatabaseDirectory(block: (TestDatabase, File) -> T): T {
    val root = File(System.getenv("SHITI_TEST_TMP") ?: System.getProperty("java.io.tmpdir"))
    require(root.isDirectory || root.mkdirs())
    val directory = Files.createTempDirectory(root.toPath(), "shiti-db-").toFile()
    val driver = JdbcSqliteDriver("jdbc:sqlite:${File(directory, "quiz.sqlite").absolutePath}")
    return try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)), directory)
    } finally { driver.close() }
}
```

- [ ] **步骤 4：** TestQuestions 仅归并迁移测试真实使用的最小题目/来源构造，StudyQuestionRef 从 data 导入；对 wrapped/counting/failing driver 保留显式注入 helper，不强制所有测试使用普通 driver：

```kotlin
package com.shiti.quiz.data.testing

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

fun singleChoice(id: String, text: String = "题干", answer: String = "A"): Question = Question(
    id = id, type = QuestionType.SINGLE, question = text, answer = listOf(answer),
    options = ('A'..'D').map { key -> Option(key = key.toString(), text = "选项$key") }
)

fun ref(question: Question, bankId: String = "bank", bankName: String = "题库"): StudyQuestionRef =
    StudyQuestionRef(bankId = bankId, bankName = bankName, question = question)
```
- [ ] **步骤 5：** 跑 `:shared:data:desktopTest :composeApp:desktopTest :desktopApp:test :desktopApp:jar` 并检查 jar 内容。确认夹具仅进入测试产物后提交：`git commit -m "test(data): share database fixtures as test sources"`。

- [ ] **步骤 6：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "test(data): share database fixtures as test sources"`。

### 任务 F2：迁移重复测试装配并保留专用驱动

**文件：** data 测试中的 SettingsStoreTest、StudyStoreTest、StudyReadProjectionTest、CatalogReadProjectionTest、BackupCodecTest、BackupCancellationTest、AiQuestionUpdateTest；按实际 helper 审核 CanonicalStateStoreTest、NormalizedStudyStateTest、CatalogIncrementalWriteTest、QuizDatabaseTransactionTest；Compose 的 StudySessionTest、StudyCloseFailureUiTest、QuestionInkDraftTest、performance/DesktopReadBenchmark。路径均以各模块 `src/desktopTest/kotlin` 为根。

- [ ] **步骤 1：** 实施前用 rg 列真实 helper 清单，保存文件、测试名称、@Test 数及驱动类型；不冻结过期“14 个文件”。先迁 SettingsStoreTest，其 helper 回调原来是 SettingsStore，新调用应取 `ctx.settings`，不是 `ctx.study`。
- [ ] **步骤 2：** 普通建库样板逐项迁到 F1；transaction/counting-driver、migration、corruption 专用装配继续保留，或通过等价注入能力复用。不能要求整个仓库 `JdbcSqliteDriver(IN_MEMORY)` 只剩一处。
- [ ] **步骤 3：** 比对每个旧→新测试的断言、独立数据库数量、故障注入与关闭路径；只删重复装配，不删测试行为。测试文件净减行合理，覆盖数量不得减少。
- [ ] **步骤 4：** 跑 data、Compose 与 desktop 全套，性能基准保留原测量条件，不把普通单测结果当性能提升。原测试总数与跳过情况逐模块对照。
- [ ] **步骤 5：提交。** `git commit -m "test: migrate repeated database setup to shared fixtures"`。

### 任务 F3：维护手册与架构文档刷新

**文件：** 新建 `docs/universal/维护手册.md`；修改 `docs/universal/架构说明.md`。

- [ ] **步骤 1：** 手册固定六节，用实际完成后的路径填写；以下为应写入的维护入口，不把尚未实施的目录描述为当前现状：

| 手册节 | 必须包含的内容 |
| --- | --- |
| 改功能去哪里 | 判题：`apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/`；文件解析：`apps/android/shared/importer/`；交卷用例：`apps/android/shared/application/`；SQL/备份：`apps/android/shared/data/`；共享页面：`apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/`；Android 页面：`apps/android/app/src/native/java/com/shiti/quiz/ui/screens/` |
| 改数据库 | 修改 fresh `.sq`、新增递增 `.sqm`、跑生成接口/迁移校验与旧库内容回归；保留 `1.db`；升版后的真实库不能靠 git revert 降级。唯一索引须按 A3 同时审计重复、冲突策略与旧格式规范化 |
| 新增模块 | settings include、版本目录、约定插件、namespace、实际依赖边界、测试与 CI 同任务接通。KMP library 插件不能用于 app/desktopApp JVM 宿主 |
| 新增业务动作 | 纯规则放 core；用例/端口放 application；data 实现；宿主注入；UI 调用。当前只有交卷和记录详情完成此试点，其余旧路径须明确列为后续，不声称全写入已迁完 |
| 提交前 | 从仓库根调用 F7，一并列出固定基线读取方式、Fresh/Packaging 参数、JDK/SDK、单一源根要求、证据目录及一次真实耗时；测试通过/跳过/缓存复用分开 |
| 发布 | 指向现有 `docs/universal/Git-Release-操作速查.md`，核对 Android/desktop 版本与应用自身签名；默认草稿发布，安装器构建、安装升级验收和正式发布分别记录，按实际授权操作 |

- [ ] **步骤 2：** 架构模块图写明 `application → core`、`data → application/core`、`importer → core`、宿主装配应用用例与 data 实现；标明 core 中保留的纯 AnswerTokenParser。删除过时迁移顺序，替换为本方案及维护手册的相对链接；另列未迁写路径/集合可见性/既有 UI 数据依赖。
- [ ] **步骤 3：** 每条路径用 Test-Path 检查，每条命令在实际实施完成后的工作树执行或明确记录未验条件。生成接口与迁移任务按 Gradle 自身依赖执行，不宣称二者存在未经证明的强制手动顺序。
- [ ] **步骤 4：提交。** `git commit -m "docs: add maintenance handbook and refresh architecture doc"`。

### 任务 F4：贡献指南与文档索引

**文件：** `CONTRIBUTING.md`、`docs/README.md`。

- [ ] **步骤 1：** 贡献指南补入维护手册和本地门禁入口。开发范围以 Android/Windows 为准，历史 Web 源码保留作旧格式参考，不增加 Web 构建/部署任务。保留已有问题反馈、贡献者与安全问题说明。
- [ ] **步骤 2：** 写明 R1–R4、解析器补样本、数据库 fresh/迁移/旧库内容三项证明、禁止专有题库/密钥/用户库/构建产物入库，以及精确文件暂存要求。标题约定与 F5 同一正则口径，数据降级不等于代码撤销。
- [ ] **步骤 3：** docs 索引链接维护手册、架构说明、两份设计依据与本方案，分别标“设计依据”“实施计划”“已验结果”，不将计划任务标成已完成。检查本轮新增或修改的相对链接；已有失效链接单列，不用未修的全仓历史链接掩盖本轮错误。
- [ ] **步骤 4：** 路径按各文档父目录解析，忽略 http(s)/mailto/锚点，处理 URL 编码和带空格路径；检查 Markdown 围栏配对、任务数与提交表一致，再提交 `docs: update contributing and docs index`。

- [ ] **步骤 5：提交。** 验收通过且提交获授权后，精确暂存本任务文件，`git commit -m "docs: update contributing and docs index"`。

### 任务 F5：PR 模板与文件卫生校验

**文件：** 新建 `.github/pull_request_template.md`、`scripts/check-pr.ps1`；修改 `.github/workflows/android-quality.yml`。复用 E3 的 `scripts/changed-files.ps1`，不再复制 Git 范围计算。

- [ ] **步骤 1：** 新建 PR 模板：

```markdown
### 改了什么

<!-- 写明任务编号、动作与用户可观察变化。 -->

### 为什么

<!-- 关联问题或实施方案任务编号。 -->

### 功能保全

- [ ] 旧入口移走前新入口已接通，已附入口对照
- [ ] 无未使用的新代码；删除的旧实现已核对消费者
- [ ] 持久化格式变化有旧字面量/旧库兼容测试
- [ ] 原有测试覆盖保留；迁移/替换测试有对应关系

### 验证

- [ ] 本地门禁通过，列出固定基线 SHA 与证据目录
- [ ] 通过、失败、错误、跳过及缓存复用分别记录
- [ ] 手动验收写明设备、步骤、结果与未验范围
```

- [ ] **步骤 2：** 新建 `scripts/check-pr.ps1`。新增二进制、凭证和数据库默认拒绝；已跟踪的八个历史 APK 保持原状，不因存在而报错。`1.db` 仅允许存量原样保留，不给所有 `sqldelight/databases/` 开白名单，也不允许修改或删除旧基线快照：

```powershell
param([string]$Title = $env:PR_TITLE, [string]$BaseRef = 'origin/main')
$ErrorActionPreference = 'Stop'
if (-not $PSBoundParameters.ContainsKey('BaseRef') -and $env:SHITI_BASE_REF) { $BaseRef = $env:SHITI_BASE_REF }
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'changed-files.ps1')
$base = Resolve-PlanBase $root $BaseRef
$violations = [System.Collections.Generic.List[string]]::new()
if ($env:GITHUB_EVENT_NAME -eq 'pull_request' -and [string]::IsNullOrWhiteSpace($Title)) {
    $violations.Add('PR 事件缺少标题。')
}
if ($Title -and $Title -notmatch '^(feat|fix|refactor|test|docs|build|ci|chore|release)(\([\w.-]+\))?!?: \S(?:.*\S)?$') {
    $violations.Add('PR 标题不符合 类型(范围): 说明 约定。')
}
$changed = @(Get-PlanChangedFiles $root $base)
foreach ($path in $changed) {
    if ($path -match '\.(apk|exe|msi|db|sqlite|sqlite3|jks|keystore|p12|pfx|pem|key)$' -or
        $path -match '(^|/)(secrets|credentials)[^/]*\.(json|properties|txt|xml)$') {
        $existed = (Invoke-PlanGit $root @('ls-tree', '--name-only', '-z', $base, '--', ":(literal)$path")) -join "`n"
        if (-not $existed) { $violations.Add("不应新增或改名引入的产物、数据库或凭证：$path") }
    }
}
# 历史数据库快照：保护既有内容，也保护暂存候选，不能让工作树反向覆盖掩盖修改。
$snapshot = 'apps/android/shared/data/src/commonMain/sqldelight/databases/1.db'
$expected = [string](@(Invoke-PlanGit $root @('rev-parse', '--verify', "${base}:$snapshot"))[0])
$fullSnapshot = Join-Path $root $snapshot
if (-not (Test-Path -LiteralPath $fullSnapshot -PathType Leaf)) {
    $violations.Add('旧 1.db 基线快照缺失或被移动。')
} else {
    $actual = [string](@(Invoke-PlanGit $root @('hash-object', "--path=$snapshot", '--', $snapshot))[0])
    if ($actual -ne $expected) { $violations.Add('旧 1.db 基线快照被修改。') }
}
$indexed = (Invoke-PlanGit $root @('ls-files', '-z', '--', ":(literal)$snapshot")) -join "`n"
if (-not $indexed) {
    $violations.Add('暂存候选删除了旧 1.db 基线快照。')
} else {
    $indexHash = [string](@(Invoke-PlanGit $root @('rev-parse', '--verify', ":$snapshot"))[0])
    if ($indexHash -ne $expected) { $violations.Add('暂存候选修改了旧 1.db 基线快照。') }
}
if ($violations.Count) {
    $violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($violations.Count) 项文件卫生违规"
}
Write-Host 'PR 文件卫生检查通过'
```

本任务不新增 schema `.db` 快照。若未来确需新增版本快照，必须在独立数据库任务中同时审阅准确路径、脱敏来源与迁移证明，再修改精确允许清单；不得在本轮把 `*.db` 或目录整体放行。历史 APK 的保留不意味着允许新增 APK 入库。

- [ ] **步骤 3：** CI 新增 PR 专用 job。PR 标题作为环境变量传入，不把不可信标题插进 PowerShell 代码：

```yaml
  pr-hygiene:
    if: github.event_name == 'pull_request'
    runs-on: windows-latest
    timeout-minutes: 10
    steps:
      - uses: actions/checkout@v4
        with:
          path: shiti
          fetch-depth: 0
      - name: Check PR title and changed files
        shell: pwsh
        working-directory: shiti
        env:
          PR_TITLE: ${{ github.event.pull_request.title }}
          SHITI_BASE_REF: ${{ github.event.pull_request.base.sha }}
        run: ./scripts/check-pr.ps1
```

- [ ] **步骤 4：** 先用草稿 Git 夹具本地验证：合法/非法标题；含引号、反引号与 `$()` 的标题作为纯文本不执行；新增 `.db`、`.sqlite`、凭证、APK 失败；八个历史 APK 未改时通过；既有 `1.db` 不变时通过，修改、暂存修改、删除或移动时失败；不存在基线会失败。已有项目 PR 获授权时再核对 hosted job，未运行 hosted CI 就记录未运行，不为校验脚本创建并合并空 PR。
- [ ] **步骤 5：提交。** 仅在实际实施获授权后精确暂存本任务文件，提交 `ci: add pull request template and file hygiene gates`。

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

**文件：** 新建 `scripts/run-local-gates.ps1`；修改 `README.md` 与维护手册。该任务不改业务代码，不安装、不提交、不发布。

- [ ] **步骤 1：** 新建以下脚本。参数 `BaseRef` 默认 `origin/main`；本轮本地验收显式传 P4 记录的基线哈希，PR CI 传事件 base SHA。脚本自行解析 merge-base，避免与 `changed-files.ps1` 的函数签名耦合；边界/卫生脚本仍各自使用共同 changed-files helper，且必须支持 `-BaseRef`，覆盖基线至工作树和未跟踪文件。

```powershell
[CmdletBinding()]
param(
    [string]$BaseRef = 'origin/main',
    [string]$SourceRoot = (Split-Path -Parent $PSScriptRoot),
    [switch]$Fresh,
    [switch]$Packaging
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$originalLocation = Get-Location
$declaredRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$source = [IO.Path]::GetFullPath($SourceRoot)
if (-not (Test-Path -LiteralPath $source -PathType Container)) { throw "源根不存在：$source" }
$android = Join-Path $source 'apps/android'
$gradle = Join-Path $android 'gradlew.bat'
if (-not (Test-Path -LiteralPath $gradle -PathType Leaf)) { throw "源根缺少 apps/android/gradlew.bat：$source" }
# 在创建日志/临时目录之前排除其他检出，不能只比较 common-dir。
$identityGit = (Get-Command git -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
$gitIdentities = @()
foreach ($candidate in @($declaredRoot, $source)) {
    $identity = @(& $identityGit -C $candidate rev-parse --absolute-git-dir)
    if ($LASTEXITCODE -ne 0 -or $identity.Count -ne 1) { throw "无法确认源根的 Git 身份：$candidate" }
    $gitIdentities += $identity[0].Trim()
}
if ($gitIdentities[0] -ne $gitIdentities[1]) { throw 'SourceRoot 属于另一工作树，尚未创建任何验证文件。' }
$runId = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 6)
$runDir = Join-Path $source ".reports/drafts/refactor-validation/$runId"
$tempDir = Join-Path $source ".reports/drafts/tmp/$runId"
New-Item -ItemType Directory -Path $runDir, $tempDir -Force | Out-Null
$environmentNames = @('SHITI_TEST_TMP', 'TEMP', 'TMP', 'SKIKO_RENDER_API',
    'SHITI_REGRESSION_ACTUAL_DIR', 'SHITI_GRADLE', 'ANDROID_HOME', 'ANDROID_SDK_ROOT')
$savedEnvironment = @{}
foreach ($name in $environmentNames) {
    $savedEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$script:gateRows = [Collections.Generic.List[object]]::new()
$script:overall = 'Running'
$script:failure = $null
$script:testSummary = $null
$script:base = $null
$script:python = $null
$script:pythonPrefix = @()
$started = [DateTime]::UtcNow

function Invoke-Native {
    param([string]$FilePath, [string[]]$Arguments)
    & $FilePath @Arguments
    $nativeExit = $LASTEXITCODE
    if ($nativeExit -ne 0) { throw "命令失败（退出码 $nativeExit）：$FilePath $($Arguments -join ' ')" }
}
function Invoke-Gradle {
    param([string[]]$Tasks, [string]$ProjectDir = $android)
    $arguments = @('--project-dir', $ProjectDir, '--console=plain') + $Tasks
    if ($Fresh) { $arguments += '--rerun-tasks' }
    Invoke-Native -FilePath $gradle -Arguments $arguments
}
function Save-Status {
    [ordered]@{
        status = $script:overall; failure = $script:failure
        sourceRoot = $source; requestedBase = $BaseRef; mergeBase = $script:base
        fresh = [bool]$Fresh; packaging = $(if ($Packaging) { 'Requested' } else { 'NotRequested' })
        startedUtc = $started.ToString('o'); updatedUtc = [DateTime]::UtcNow.ToString('o')
        elapsedSeconds = [Math]::Round(([DateTime]::UtcNow - $started).TotalSeconds, 2)
        gates = @($script:gateRows.ToArray()); tests = $script:testSummary
    } | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $runDir 'status.json') -Encoding utf8
}
function Invoke-Gate {
    param([string]$Name, [scriptblock]$Body)
    $row = [ordered]@{ name = $Name; status = 'Running'; seconds = 0; error = $null }
    $script:gateRows.Add($row)
    $watch = [Diagnostics.Stopwatch]::StartNew()
    $log = Join-Path $runDir ('{0:D2}-{1}.log' -f $script:gateRows.Count, $Name)
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    Save-Status
    try {
        & $Body 2>&1 | Tee-Object -FilePath $log | Out-Host
        $row.status = 'Passed'
    } catch {
        $row.status = 'Failed'
        $row.error = $_.Exception.Message
        $row.error | Add-Content -LiteralPath $log -Encoding utf8
        throw
    } finally {
        $watch.Stop()
        $row.seconds = [Math]::Round($watch.Elapsed.TotalSeconds, 2)
        Save-Status
    }
}
function Write-TestEvidence {
    $testTasks = [ordered]@{
        'shared/application' = 'desktopTest'; 'shared/importer' = 'desktopTest'
        'shared/core' = 'desktopTest'; 'shared/data' = 'desktopTest'
        'shared/ai' = 'desktopTest'; 'shared/cloud' = 'desktopTest'
        'composeApp' = 'desktopTest'; 'desktopApp' = 'test'; 'app' = 'testNativeDebugUnitTest'
    }
    $rows = @()
    foreach ($module in $testTasks.Keys) {
        $folder = Join-Path $android "$module/build/test-results/$($testTasks[$module])"
        $files = @(if (Test-Path -LiteralPath $folder) { Get-ChildItem -LiteralPath $folder -File -Filter 'TEST-*.xml' })
        $row = [ordered]@{ module = $module; total = 0L; failed = 0L; errors = 0L
            skipped = 0L; passed = 0L; xmlFiles = $files.Count; xmlWrittenThisRun = 0; reusedXml = 0 }
        foreach ($file in $files) {
            [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw
            foreach ($suite in $xml.SelectNodes('/testsuite | /testsuites/testsuite')) {
                $row.total += [long]$suite.GetAttribute('tests')
                $row.failed += [long]$suite.GetAttribute('failures')
                $row.errors += [long]$suite.GetAttribute('errors')
                $row.skipped += [long]$suite.GetAttribute('skipped')
            }
            if ($file.LastWriteTimeUtc -ge $started) { $row.xmlWrittenThisRun++ } else { $row.reusedXml++ }
        }
        $row.passed = $row.total - $row.failed - $row.errors - $row.skipped
        $rows += [PSCustomObject]$row
    }
    $reusedTasks = @(Get-ChildItem -LiteralPath $runDir -File -Filter '*.log' |
        Select-String -Pattern '^> Task .*:(desktopTest|test|testNativeDebugUnitTest) (UP-TO-DATE|FROM-CACHE)$' |
        ForEach-Object { $_.Line } | Sort-Object -Unique)
    $script:testSummary = [ordered]@{
        total = [long](($rows | Measure-Object total -Sum).Sum)
        passed = [long](($rows | Measure-Object passed -Sum).Sum)
        failed = [long](($rows | Measure-Object failed -Sum).Sum)
        errors = [long](($rows | Measure-Object errors -Sum).Sum)
        skipped = [long](($rows | Measure-Object skipped -Sum).Sum)
        modules = $rows; reusedTestTasks = $reusedTasks
        note = 'XML 是现有结果汇总；UP-TO-DATE/FROM-CACHE 与旧 XML 不代表本次重新执行测试。'
    }
    @("整体门禁状态：$script:overall", "Fresh：$([bool]$Fresh)",
        ($rows | Format-Table -AutoSize | Out-String),
        "total=$($script:testSummary.total) passed=$($script:testSummary.passed) failed=$($script:testSummary.failed) errors=$($script:testSummary.errors) skipped=$($script:testSummary.skipped)",
        $script:testSummary.note, ($reusedTasks -join "`n")) |
        Set-Content -LiteralPath (Join-Path $runDir 'tests.txt') -Encoding utf8
    if ($script:overall -eq 'Passed') {
        if (@($rows | Where-Object { $_.xmlFiles -eq 0 }).Count -gt 0) { throw '部分必需测试任务缺少 XML，不能确认全量门禁通过。' }
        if ($script:testSummary.failed -gt 0 -or $script:testSummary.errors -gt 0) { throw '测试 XML 中仍有失败或错误。' }
        if ($Fresh -and (@($rows | Where-Object { $_.reusedXml -gt 0 }).Count -gt 0 -or $reusedTasks.Count -gt 0)) {
            throw 'Fresh 模式检测到旧 XML 或缓存测试任务，不能声称本次全量重跑。'
        }
    }
}

try {
    Set-Location -LiteralPath $source
    $env:SHITI_TEST_TMP = $tempDir; $env:TEMP = $tempDir; $env:TMP = $tempDir
    $env:SKIKO_RENDER_API = 'SOFTWARE'
    $env:SHITI_REGRESSION_ACTUAL_DIR = Join-Path $runDir 'parser-actual'
    $env:SHITI_GRADLE = $gradle
    Invoke-Gate '环境与基线' {
        if ($PSVersionTable.PSVersion.Major -lt 7) { throw '请使用 pwsh 7 运行此脚本。' }
        Get-Command pwsh -CommandType Application -ErrorAction Stop | Select-Object -First 1 | Out-Null
        $script:git = (Get-Command git -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
        $declaredCommon = @(Invoke-Native $script:git @('-C', $declaredRoot, 'rev-parse', '--path-format=absolute', '--git-common-dir'))
        $sourceCommon = @(Invoke-Native $script:git @('-C', $source, 'rev-parse', '--path-format=absolute', '--git-common-dir'))
        $declaredGitDir = @(Invoke-Native $script:git @('-C', $declaredRoot, 'rev-parse', '--absolute-git-dir'))
        $sourceGitDir = @(Invoke-Native $script:git @('-C', $source, 'rev-parse', '--absolute-git-dir'))
        $declaredHead = @(Invoke-Native $script:git @('-C', $declaredRoot, 'rev-parse', 'HEAD'))
        $sourceHead = @(Invoke-Native $script:git @('-C', $source, 'rev-parse', 'HEAD'))
        if (($declaredCommon -join '').Trim() -ne ($sourceCommon -join '').Trim() -or
            ($declaredGitDir -join '').Trim() -ne ($sourceGitDir -join '').Trim() -or
            ($declaredHead -join '').Trim() -ne ($sourceHead -join '').Trim()) { throw 'SourceRoot 与脚本所在检出不是同一仓库状态。' }
        foreach ($relative in @('apps/android/gradlew.bat', 'apps/android/settings.gradle.kts', 'apps/android/shared/core/build.gradle.kts')) {
            if ((Get-FileHash -LiteralPath (Join-Path $source $relative)).Hash -ne
                (Get-FileHash -LiteralPath (Join-Path $declaredRoot $relative)).Hash) { throw "SourceRoot 文件指纹不同：$relative" }
        }
        $script:base = (@(Invoke-Native $script:git @('-C', $source, 'merge-base', $BaseRef, 'HEAD')) -join '').Trim()
        if ($script:base -notmatch '^[0-9a-f]{40,64}$') { throw '未能解析本轮 merge-base。' }
        if (-not $env:JAVA_HOME) { throw '缺少 JAVA_HOME；请指向包含 jpackage 的完整 JDK 17 或 21。' }
        $java = Join-Path $env:JAVA_HOME 'bin/java.exe'
        if (-not (Test-Path -LiteralPath $java)) { throw "JAVA_HOME 下没有 java.exe：$env:JAVA_HOME" }
        Invoke-Native $java @('-version')
        $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
        if (-not $sdk -or -not (Test-Path -LiteralPath (Join-Path $sdk 'platforms/android-34/android.jar'))) { throw '缺少 Android API 34 SDK；检查 ANDROID_HOME/ANDROID_SDK_ROOT。' }
        if ($env:ANDROID_HOME -and $env:ANDROID_SDK_ROOT -and
            [IO.Path]::GetFullPath($env:ANDROID_HOME) -ne [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT)) { throw 'ANDROID_HOME 与 ANDROID_SDK_ROOT 不一致。' }
        $env:ANDROID_HOME = $sdk; $env:ANDROID_SDK_ROOT = $sdk
        $pythonCommand = Get-Command python -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($pythonCommand) { $script:python = $pythonCommand.Source } else {
            $script:python = (Get-Command py -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
            $script:pythonPrefix = @('-3')
        }
        Invoke-Native $script:python ($script:pythonPrefix + @('--version'))
        if ($Packaging) {
            if (-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/jpackage.exe'))) { throw 'Packaging 需要完整 JDK 的 jpackage.exe。' }
            foreach ($tool in @('candle.exe', 'light.exe')) {
                $command = Get-Command $tool -CommandType Application -ErrorAction Stop | Select-Object -First 1
                if ([Diagnostics.FileVersionInfo]::GetVersionInfo($command.Source).FileMajorPart -ne 3) { throw "Packaging 需要 PATH 中的 WiX 3：$tool" }
            }
        }
        Write-Output "SourceRoot=$source; merge-base=$script:base; Fresh=$([bool]$Fresh); Packaging=$([bool]$Packaging)"
    }
    Invoke-Gate '夹具完整性' { & (Join-Path $source 'scripts/verify-fixtures.ps1') }
    Invoke-Gate 'PR文件卫生' { & (Join-Path $source 'scripts/check-pr.ps1') -BaseRef $script:base }
    Invoke-Gate '依赖边界与文件体量' { & (Join-Path $source 'scripts/check-boundaries.ps1') -BaseRef $script:base }
    Invoke-Gate 'Gradle脚本解析' { Invoke-Gradle -Tasks @('help', '--offline') }
    Invoke-Gate '共享六模块单测' {
        Invoke-Gradle -Tasks @(':shared:application:desktopTest', ':shared:importer:desktopTest', ':shared:core:desktopTest',
            ':shared:data:desktopTest', ':shared:ai:desktopTest', ':shared:cloud:desktopTest')
    }
    Invoke-Gate '数据库迁移校验' { Invoke-Gradle -Tasks @(':shared:data:verifyCommonMainQuizDatabaseMigration') }
    Invoke-Gate 'Compose与桌面测试' { Invoke-Gradle -Tasks @(':composeApp:desktopTest', ':desktopApp:test') }
    Invoke-Gate 'Android单测' { Invoke-Gradle -Tasks @(':app:testNativeDebugUnitTest') }
    Invoke-Gate '外部解析器回归' {
        $regression = Join-Path $source 'test/native-parser-regression'
        Invoke-Gradle -Tasks @('run') -ProjectDir (Join-Path $regression 'runner')
        Invoke-Native $script:python ($script:pythonPrefix + @((Join-Path $regression 'tools/compare_regression.py')))
    }
    Invoke-Gate 'AndroidLint与双构建' {
        Invoke-Gradle -Tasks @(':app:lintNativeDebug', ':app:lintNativeRelease', ':app:assembleNativeDebug', ':app:assembleNativeRelease')
    }
    Invoke-Gate '桌面Jar构建' { Invoke-Gradle -Tasks @(':desktopApp:jar') }
    Invoke-Gate '产物证据' {
        $apk = Join-Path $android 'app/build/outputs/apk/native/debug/app-native-debug.apk'
        $jar = Join-Path $android 'desktopApp/build/libs'
        if (-not (Test-Path -LiteralPath $apk)) { throw 'Debug APK 缺失。' }
        Get-FileHash -LiteralPath $apk -Algorithm SHA256 | Format-List | Out-String |
            Set-Content -LiteralPath (Join-Path $runDir 'apk-sha256.txt') -Encoding utf8
        $jars = @(Get-ChildItem -LiteralPath $jar -File -Filter '*.jar')
        if ($jars.Count -eq 0) { throw 'desktopApp JAR 缺失。' }
        $jars | Get-FileHash -Algorithm SHA256 | Format-List | Out-String |
            Set-Content -LiteralPath (Join-Path $runDir 'desktop-jar-sha256.txt') -Encoding utf8
    }
    if ($Packaging) {
        Invoke-Gate 'Windows安装包构建' {
            Invoke-Gradle -Tasks @(':desktopApp:packageExe', ':desktopApp:packageMsi')
            foreach ($extension in @('exe', 'msi')) {
                $folder = Join-Path $android "desktopApp/build/compose/binaries/main/$extension"
                $packages = @(Get-ChildItem -LiteralPath $folder -File -Filter "*.$extension")
                if ($packages.Count -eq 0) { throw "打包任务没有产生 $extension。" }
                $packages | Get-FileHash -Algorithm SHA256 | Format-List | Out-String |
                    Set-Content -LiteralPath (Join-Path $runDir "$extension-sha256.txt") -Encoding utf8
            }
        }
    }
    Invoke-Gate '空白与行尾' { Invoke-Native $script:git @('-C', $source, '-c', 'core.safecrlf=false', 'diff', '--check', $script:base) }
    $script:overall = 'Passed'
} catch {
    $script:overall = 'Failed'
    $script:failure = $_.Exception.Message
} finally {
    try {
        try { Write-TestEvidence } catch {
            $script:overall = 'Failed'
            $script:failure = (@($script:failure, $_.Exception.Message) | Where-Object { $_ }) -join '; '
        }
        Save-Status
        if ($script:overall -eq 'Failed') {
            "最终状态 Failed：$script:failure" | Add-Content -LiteralPath (Join-Path $runDir 'tests.txt') -Encoding utf8
        }
    } finally {
        Set-Location -LiteralPath $originalLocation.Path
        foreach ($name in $environmentNames) {
            if ($null -eq $savedEnvironment[$name]) {
                Remove-Item -LiteralPath "Env:$name" -ErrorAction SilentlyContinue
            } else {
                [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], 'Process')
            }
        }
    }
}
if ($script:overall -ne 'Passed') { throw "门禁未通过：$script:failure；证据：$runDir。若出现源根编码/路径编译错误，请通过已验证的 ASCII SourceRoot 重跑，不要混用或自动清理缓存。" }
Write-Host "`n全部门禁通过。total=$($script:testSummary.total) passed=$($script:testSummary.passed) skipped=$($script:testSummary.skipped)。证据：$runDir" -ForegroundColor Green
```

- [ ] **步骤 2：** 在 `README.md` 补充从仓库根执行的命令：`pwsh -File scripts/run-local-gates.ps1 -BaseRef $base`。先按本节全量入口读取 `$base`。已有 ASCII 别名可用时，例：`pwsh -File scripts/run-local-gates.ps1 -SourceRoot 'C:\shiti' -BaseRef $base -Fresh`；此例必须先通过同一工作树检查，不能把“相同 common-dir”当作“相同检出”。本审核时 `C:\shiti` 的 absolute-git-dir/HEAD 与当前 D 根相同，而 `X:\` 的 absolute-git-dir 指向 `.git/worktrees/拾题`，因此当前 X 路径不可用作当前 dirty 工作树的别名。`-Packaging` 仅在 PATH 中实际存在 WiX 3 且完整 JDK 有 jpackage 时启用，输出 EXE/MSI 后不执行安装与发布。源码根只选一次，脚本不创建映射、不切换到另一个检出、不清理现有缓存。
- [ ] **步骤 3：** 实施时先用 PowerShell Parser 检查脚本语法，再用临时 stub native 命令和抛错 `.ps1` 验证立即失败、非零退出码、环境/cwd 恢复、状态文件和日志。stub 仅用于控制流测试，不能替代真实 Gradle/产物证据。确认真实新模块都已存在后运行 `-Fresh` 全量门禁，记录耗时、total/passed/failure/error/skipped 和 APK SHA；UP-TO-DATE/FROM-CACHE 只能算复用已有结果。
- [ ] **步骤 4：** 将一次真实完整日志路径与总耗时写入维护手册，分别注明“本地门禁”“可选打包”“设备/安装验收”状态；未执行设备或安装操作不写成通过。脚本在失败分支不打印绿色“全部通过”。
- [ ] **步骤 5：提交。** `git commit -m "build: add single local gates script"`，仅在本轮提交已获授权时执行。产物、日志和临时文件留在草稿/既定构建目录，不读用户数据库。

**验收边界：** Release 构建完成不代表签名证书验证或发布完成；EXE/MSI 构建完成不代表安装、升级、卸载验收。实际脚本入库前，`-Fresh` 结果必须来自完整的新测试运行，不能只靠本审核文件中的静态语法检查。

## 验证矩阵与放行判据

**P4 的历史参考。** 诊断报告第六节记录 2026-11-27 10:35 的续修矩阵为 677 total / 676 passed / 0 failure / 0 error / 1 skipped，含迁移校验、Lint、Debug/Release 和 EXE/MSI 构建。它是已记录的历史结果，不是本次方案复核的新测试。本方案正式开工仍须按 P2/P4 对候选提交重新验证，不能复制数字充当当前基线。

| 阶段 | 必须运行的自动化范围 | 人工/设备验收与完成边界 |
| --- | --- | --- |
| 0 | 当前七模块测试、每迁一个模块的编译/测试、Debug 与桌面 JAR、配置解析 | 版本、source-set、Manifest、SDK/JVM 与行为等价；APK 分别记录哈希，不以哈希相同强行判断等价 |
| A | application/importer 新增测试、其余模块全套、接口生成、SQLDelight 迁移与解析器回归 | 真实旧库副本的内容升级验收；缺样本不放行 A3；不能只证明 schema 相同 |
| B | core 队列、Android 原生、Compose/desktop 会话及真实 UI、双端构建 | 四组导航、旧状态恢复、一击开始、跨轮、批量/背题、未答退出、保存失败留页、全部旧入口 |
| C | application/data 全套、Android storage/考试/设置快照、StudySessionTest 与 StudyCloseFailureUiTest、双端构建 | 首次结果不被重复覆盖；记录/错题/草稿原子；超时与失败重试；强制内容旧快照顺序与重启结果 |
| D | 单记录迁移/损坏/性能计数测试、原生适配、Android/Compose/desktop 全套 | 同一旧记录双端字段一致，筛选、重练、删除、重试均可用 |
| E | 全量九模块测试、迁移、外部回归、Lint、Debug/Release 与 JAR；具备工具条件时 EXE/MSI | 跨端备份副本往返；真实库与历史产物不被覆盖；未做安装验收就保持未完成 |
| F | F7 Fresh 全量，加脚本失败分支/夹具/PR/边界/文档检查，测试行为与原断言不减 | 按维护手册从准备环境到门禁实际走通，记录耗时；未执行设备/签名/安装/远程 CI 均不得勾选 |

**P2/P4 的开工前命令范围。** 此时新模块和正式 scripts 尚不存在，使用诊断报告保存的 verify-final.ps1 命令清单，在候选副本调用现有 wrapper。核心任务如下；每次调用后立即检查退出码，外部回归单独执行：

```powershell
$ErrorActionPreference = 'Stop'
$root = (Get-Location).Path
$android = Join-Path $root 'apps/android'
$gradle = Join-Path $android 'gradlew.bat'
Push-Location $android
try {
    & $gradle help --offline --console=plain
    if ($LASTEXITCODE -ne 0) { throw '基线脚本解析失败' }
    & $gradle :shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest :composeApp:desktopTest :desktopApp:test :app:testNativeDebugUnitTest :shared:data:verifyCommonMainQuizDatabaseMigration :app:lintNativeDebug :app:assembleNativeDebug :app:assembleNativeRelease :desktopApp:jar --rerun-tasks --console=plain
    if ($LASTEXITCODE -ne 0) { throw '候选续修矩阵失败' }
} finally { Pop-Location }
& (Join-Path $root 'test/native-parser-regression/run-external-regression.ps1')
```

现有 WiX/JDK 可用时另跑 `:desktopApp:packageExe :desktopApp:packageMsi` 并立即检查退出码；否则记录待打包，不安装新工具来掩盖环境缺口。公式比较 KaTeX/RaTeX 属专项，仍保留 CI 原任务；普通构建因条件跳过的用例不计为通过。

**阶段 F 之后的统一全量入口。** 从仓库根执行；BaseRef 只从已验文件读取，不粘贴猜测哈希：

```powershell
$base = (Get-Content -LiteralPath '.reports/drafts/refactor-baseline/baseline-sha.txt' -Raw).Trim()
if ($base -notmatch '^[0-9a-f]{40,64}$') { throw '缺少 P4 固定基线' }
pwsh -File scripts/run-local-gates.ps1 -BaseRef $base -Fresh
if ($LASTEXITCODE -ne 0) { throw '全量门禁失败' }
# 工具条件满足且本次需要安装包构建时，使用同一命令追加 -Packaging。
```

脚本以同一源根运行；ASCII 路径必须验证是同一 absolute-git-dir，不能把另一个 linked worktree 当作别名。临时文件与证据只放草稿目录，不能通过清缓存、删除旧日志/产物或换根后继续复用旧成功日志来取得绿灯。普通模式可复用缓存，但必须标明；Fresh 模式不把旧 XML、UP-TO-DATE 或 FROM-CACHE 宣称为新执行。

**每阶段 R1–R4 证据。** 保存旧入口→新入口表、旧字面量/旧库回归、测试名称/断言/故障点对应表、逐模块 total/pass/failure/error/skip、命令/源根/退出码/耗时及产物 SHA-256。QuizRepositoryExamPersistenceTest 当前有九项旧测试，全部保留并叠加新增用例；不再引用过期“四项”计数。

## 风险、停止点与范围外事项

| 风险/条件 | 执行规则 |
| --- | --- |
| 未提交续修或其他并行工作 | 先保存精确候选清单；不 stash、不丢工作、不自动提交，按 P1–P4 建固定基线 |
| 历史库重复 ID、opaque 分区或旧格式尚未审计 | A3 停止点：真实副本+合成历史夹具，未证明无损不得加可发行索引；OR REPLACE 不能作为冲突解决 |
| 原子交卷回归、before/after 故障点或旧快照测试失败 | C3 停止点：先修串行、失败传播与 contentRevision；保留稳定答卷 ID 和原答案，不弱化断言 |
| 测试夹具仅在 data 可见或泄入 main | F1 停止点：三个消费者分别验证；只共享 test 源码，不把夹具搬进 desktopMain |
| 导航/会话重构丢入口或覆盖跨轮答案 | B2 保留旧枚举名；B4 区分题目身份/每次出现身份，逐项核对所有现有工具与偏好 |
| 代码回退时数据库已升级 | 先保留升版前/当前副本并验证兼容；源码 revert 不代表数据降级。已发布优先前向修复，不自动改真实库或删索引 |
| 发布包与忽略规则 | 已跟踪历史 APK 保留，新增构建产物不入库；不要求为重构先清理归档 |
| Gradle/插件/路径差异 | 只迁配置，不升级工具链；路径过滤按仓库根，真实 CI 状态与本地验证分开；本地关键 API以当前 Kotlin 1.9.24/SQLDelight 2.0.2 编译为准 |

以下保留为后续独立工作，不将它们悄悄删掉或冒充本方案已完成：按讲义原题号选范围、3–5 名学生可用性实测、Windows 安装/升级/卸载验收、桌面首页按需加载、工具链升级、其余业务写入迁入 application、五个可变集合的完整封装与更多 Android 页面共享化。当前所有已有对应功能仍按原入口保全。

## 提交顺序一览

```text
0.1  build: adopt version catalog
0.2  build: add KMP library convention plugin
0.3  chore: add editorconfig and dependabot
0.4  ci: watch build logic and scripts
A1   feat(build): add :shared:application module skeleton
A2   refactor(core): move file parsing into :shared:importer
A3   feat(data): unique index on learning_entry.entry_id
B1   feat(core): add cycling random practice queue
B2   refactor(android): four-tab navigation
B3   refactor(desktop): four-section navigation
B4   feat: unlimited random practice (android + desktop)
B5   feat(desktop): resume last sequential practice
C0   refactor(core): move study record models into shared core
C1   feat(application): define SubmitExam use case and port
C2   feat(data): settle exam with draft in one transaction
C3   refactor(android): route exam settlement through use case
C4   refactor(desktop): route exam settlement through use case
D1   feat(data): single-record query by id
D2   refactor: read study record detail through query contract
E2   refactor(android): remove exam settlement superseded by use case
E3   ci: add pilot dependency boundary gates
F1   test(data): share database fixtures as test sources
F2   test: migrate repeated database setup to shared fixtures
F3   docs: add maintenance handbook and refresh architecture doc
F4   docs: update contributing and docs index
F5   ci: add pull request template and file hygiene gates
F6   test: add fixture manifest and integrity check
F7   build: add single local gates script
```

共 30 项任务，28 项产出提交；0.5 为拆分规则、E1 为审计。表中的提交标题与任务对应，不代表已实际提交。提交后如有需保留数据库已被新构建打开，不能仅靠撤销源码恢复用户数据。

## 本次定稿的校验边界

本轮完成源码对照、任务/提交覆盖、Markdown 结构、嵌入 PowerShell 语法和可安全隔离的门禁行为核查。草稿与核查证据放在 `.reports/drafts/final-plan-review/`。未运行本方案的 Gradle 重构构建、真实用户库迁移、设备测试、安装器安装、远程 CI、提交或发布；最终方案可审阅不等于其中产品工作已实施。

核对构建/迁移规则时使用的官方参考：

- [Gradle Version Catalogs](https://docs.gradle.org/current/userguide/version_catalogs.html)：插件 alias 与 apply false、included build 显式导入版本目录。
- [GitHub Actions Workflow syntax](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax)：paths 相对仓库根，不随 working-directory 改变。
- [GitHub Actions Script injections](https://docs.github.com/en/actions/concepts/security/script-injections)：PR 标题通过环境变量传入，不插入 run 源码。
- [SQLDelight 2.0.2 Android migrations](https://sqldelight.github.io/sqldelight/2.0.2/android_sqlite/migrations/)：编号迁移、schema 校验及 verify 任务；当前历史数据库快照保全规则以本仓库为准。
