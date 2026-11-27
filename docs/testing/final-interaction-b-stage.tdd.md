# 最终交互方案（B 阶段）TDD 证据报告

| | |
| --- | --- |
| 日期 | 2026-11-27 |
| 工作树 | `C:\Users\30458\.codex\worktrees\shiti-final-interaction\拾题`（映射 `Y:`，分支 `codex/9`） |
| 方案 | [docs/superpowers/plans/2026-11-27-shiti-refactor-final-plan.md](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md) 阶段 B + 答案/AI 识别修复 |
| 验证环境 | `JAVA_HOME=D:\Android\jdk21\jdk-21.0.13.1+2`、`ANDROID_HOME=D:\Android\SDK`（`apps/android/local.properties` → `sdk.dir=D:/Android/SDK`） |

## 用户旅程

1. 作为学生，打开应用看到「刷题｜题库｜复习｜我的」四组导航，错题本/收藏夹/学习记录收进「复习」。
2. 作为学生，点「直接开始」进入不限题数的随机练习，题池刷完自动进入下一轮，随时「结束并保存」。
3. 作为桌面用户，重启应用后点「继续上次」，直接回到上次的范围、题型、模式与位置作答。

## 红灯（RED）证据

| 用例 | 红灯形态 | 输出 |
| --- | --- | --- |
| `RandomPracticeQueueTest`（6 例，`shared/core`） | 类不存在 → 编译失败 | 实现后全绿 |
| `RouteSnapshotCompatibilityTest` / `ShitiAppShell` Review 分支 | 编译失败 `'when' expression must be exhaustive, add necessary 'Review' branch` | `ShitiAppShell.kt:299` |
| `UnlimitedPracticeTest`（5 例，桌面） | 编译失败 `Unresolved reference: createRandom` / `extend` | `composeApp:compileTestKotlinDesktop FAILED` |
| `PracticeContinuationTest`（2 例，桌面） | 编译失败 `Unresolved reference: PracticeContinuation` / `progressSnapshot` / `resumableProgress` | `composeApp:compileTestKotlinDesktop FAILED` |
| `DesktopUiFlowTest.directStartCyclesAndSavesOnlySubmittedAnswers`、`homeContinueStartsAtTheSavedPositionAfterRestart` | `java.lang.AssertionError`（按钮与路由缺失） | 9 tests completed, 3 failed |
| `AiFeatureServiceTest`（4 例 AI 识别） | `java.lang.AssertionError` 于 399/409/419/429 行 | 42 tests completed, 4 failed |
| `QuizRepositoryStudyBoundaryTest`（3 例 Android 随机练习） | 先被导航编译错误挡住，修完后暴露测试自身漏勾选选项 | 34 tests completed, 1 failed |
| `QuestionEditingAnswerRegressionTest`（JUDGE/MATCHING 校验） | `AssertionError` 于 87/121 行（第三条选项、越界子答案未被拒） | 348 tests completed, 2 failed |

> 说明：AI 用例首轮出现 `InvalidTestClassError … should be void`，属测试装配错误（表达式体返回非 `Unit`），已改为块体后再取得真实业务 RED；不能把装配错误当作红灯。

## 绿灯（GREEN）结果

命令（统一在 `Y:\apps\android` 执行，同一时刻只跑一个 Gradle）：

```powershell
.\gradlew.bat :app:testNativeDebugUnitTest :composeApp:desktopTest :shared:ai:desktopTest --console=plain --offline
.\gradlew.bat :app:assembleNativeDebug :desktopApp:packageDistributionForCurrentOS --console=plain --offline
```

| 套件 | 测试文件 | 用例 | 失败 | 错误 | 跳过 | 结果 |
| --- | --- | --- | --- | --- | --- | --- |
| `:app:testNativeDebugUnitTest` | 61 | 348 | 0 | 0 | 1 | PASS |
| `:composeApp:desktopTest` | 35 | 150 | 0 | 0 | 0 | PASS |
| `:shared:ai:desktopTest` | 1 | 42 | 0 | 0 | 0 | PASS |
| 合计 | 97 | 540 | 0 | 0 | 1 | PASS |

构建产物：`:app:assembleNativeDebug` 成功，`app/build/outputs/apk/native/debug/app-native-debug.apk`，SHA-256 `9d35379396239a50d2d30cbec67c5291e0ef1425951db2e596dc461fa10c6473`；`:desktopApp:packageDistributionForCurrentOS` 产出 `ShitiQuiz-0.9.22.exe` / `.msi`。

## 保证清单

| # | 保证 | 用例 | 类型 | 结果 |
| --- | --- | --- | --- | --- |
| 1 | 随机队列每轮把整池出完且不重复，池空自动开新一轮 | `RandomPracticeQueueTest.cyclesWhenPoolIsExhausted` | unit | PASS |
| 2 | 空池返回 null，单题池持续返回同题 | `RandomPracticeQueueTest.emptyPoolReturnsNull` / `poolOfOneKeepsReturningIt` | unit | PASS |
| 3 | 随机会话可无限扩展，重复题目按会话位置分别计分 | `UnlimitedPracticeTest.cyclesWithoutCollapsingRepeatedQuestionResults` | unit | PASS |
| 4 | 首轮优先未练题，仍覆盖整池 | `UnlimitedPracticeTest.firstRoundPrioritizesUnseen...` | unit | PASS |
| 5 | 中途结束只保存已提交题目，不计未作答的下一题 | `UnlimitedPracticeTest.partialExitDoesNotCountTheUnansweredNextQuestion`、`DesktopUiFlowTest.directStartCyclesAndSavesOnlySubmittedAnswers` | unit + UI | PASS |
| 6 | 续练元数据编解码可往返，非法版本/内容被拒 | `PracticeContinuationTest.metadataRoundTrip...` | unit | PASS |
| 7 | 旧版顺序进度（含 `FILTER:` 键）可迁移为新版续练元数据 | `PracticeContinuationTest.homeContinuationRestoresTheExactFilteredGroup...` | unit | PASS |
| 8 | 桌面重启后「继续上次」直达上次位置而非设置页 | `DesktopUiFlowTest.homeContinueStartsAtTheSavedPositionAfterRestart` | UI | PASS |
| 9 | 桌面侧栏展示四组导航 | `DesktopUiFlowTest.navigationShowsFourRequiredSections` | UI | PASS |
| 10 | Android 旧路由快照名（`Home`）迁移为 `Study` | `RouteSnapshotCompatibilityTest` | unit | PASS |
| 11 | Android「复习」三页签顺序固定 | `ReviewHubSectionTest` | unit | PASS |
| 12 | Android 无限随机：跨轮继续、优先未练、排除斩题、按位置计数 | `QuizRepositoryStudyBoundaryTest.unlimitedRandomPractice*`（3 例） | unit | PASS |
| 13 | 随机模式退出仍走既有笔迹保存链路 | `AndroidInkExitWiringRegressionTest` | unit | PASS |
| 14 | AI 识别拒绝越界 matching 子答案 | `AiFeatureServiceTest.recognitionRejectsMatchingSubAnswerOutsideParentOptions` | unit | PASS |
| 15 | AI 识别拒绝部分结构化结果而非静默丢题 | `AiFeatureServiceTest.recognitionRejectsPartialStructuredResults...` | unit | PASS |
| 16 | AI 识别拒绝未知阅读子题类型而非降级为单选题 | `AiFeatureServiceTest.recognitionRejectsUnknownReadingSubQuestionType...` | unit | PASS |
| 17 | JUDGE 选项归一为 A 正确/B 错误并保留答案语义 | `AiFeatureServiceTest.recognitionNormalizesJudgeOptionsToTrueAndFalse` | unit | PASS |
| 18 | 题库编辑器拒绝 JUDGE 多余选项与非常规标记 | `QuestionEditingAnswerRegressionTest.judgeEditorsRejectExtraOrNonStandardOptionKeys` | unit | PASS |
| 19 | 题库编辑器拒绝 MATCHING 子答案越出共享选项 | `QuestionEditingAnswerRegressionTest.matchingEditorRejectsAnswersOutsideTheSharedOptions` | unit | PASS |

## 已知缺口

- Android 首页第三入口文案为「继续练习」（进入按范围练习设置，默认续接上次进度），与方案文本「继续上次」用语不同；桌面已按方案提供独立「继续上次」直达按钮。
- 方案阶段 C–F（`shared/application` 写入用例收口、模块拆分、文档与门禁脚本）未开始，本报告只覆盖阶段 B 与答案/AI 识别修复。
- `:app:testNativeDebugUnitTest` 有 1 例既有跳过（非本次新增）；未新增跳过。
- 未执行真机/模拟器安装冒烟；本轮证据为 JVM 单测 + 双端构建产物。
