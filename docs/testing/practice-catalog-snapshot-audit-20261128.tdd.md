# 题库变更与分组练习快照审计（2026-11-28）

> 本地审计范围：桌面 Compose 已提交题快速编辑，以及 Native 分组练习向非当前来源题库追加题目。修复/回归均未推送或发布；未读取真实用户数据库。

## 桌面快速编辑：有效 RED → 最小修复 → GREEN

StudySession.withAnswer 对已提交练习题拒绝再答，results 保存原题目判题结果；replaceQuestion 只更新会话 refs。但快速编辑入口此前只检查非考试、会话未锁定和用户设置。即时练习的单题提交不会锁定整个会话，所以当前题提交后仍可打开编辑器：题干/选项/答案可以改，已提交反馈与记录仍属于旧题目，画面和结果会脱节。

- 回归：[DesktopUiFlowTest](../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/DesktopUiFlowTest.kt#L102-L118) 走真实 SQLite 与 Compose 语义交互：开启快速编辑，开始即时练习，提交错误答案，验证反馈出现且“快速编辑”按钮消失。
- RED（修复前）：:composeApp:desktopTest --tests 'com.shiti.quiz.compose.DesktopUiFlowTest.submittedPracticeQuestionCannotBeQuickEditedInPlace' 实际编译并运行 1 个测试，业务断言 assertDoesNotExist 失败：发现 1 个可点击的“快速编辑”按钮；0 个 test errors。该 RED 是目标 UI 行为失败，不是编译或夹具错误。
- 最小修复：[SharedStudyPage](../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/SharedStudyPage.kt#L670-L676) 在显示条件中增加 active.index !in active.results。未改 replaceQuestion、答案结算、CAS 写入或历史记录快照；尚未提交的当前题仍可快速编辑。
- GREEN：同一目标测试修复后通过；完整 DesktopUiFlowTest 类 8/8 通过，Fresh 后再次由整套 Compose/Desktop 门禁验证。
- 检查点：7fa0d5b（有效 RED 测试）、9db3809（GREEN 修复）。

## 分组来源库追加：快照保留边界

[Native 回归](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeCatalogAppendTransitionTest.kt#L34-L104) 先提交同组来源库 B 的题，再切换到活动题库 A，最后向非当前题库 B 追加一题。测试确认追加不会把新增题塞入已经捕获的本轮题目快照，也不更换已答/当前题目的会话身份；B 的作答与来源信息保留，A 仍可作答，最终记录可完整结算并在重新打开数据库后读回。

该行为符合当前快照语义，未确认 append 缺陷，因此没有为它制造 RED 或改生产代码。定向 :app:testNativeDebugUnitTest --tests 'com.shiti.quiz.state.PracticeCatalogAppendTransitionTest' 通过 1/1，0 failure/error/skip。检查点：f0fa5bf。

## 其他活动会话写回路径审阅

- 单题 AI 确认写回只改 analysis；代码提示题干、选项、答案及本次成绩保持不变。
- 图片/墨迹路径只保存 inkStrokes，不会改答案或重新评分。
- 两条路径更新当前 refs 时不重写已提交 results / 历史 StudyRecord；这是历史快照边界，本轮没有证据表明它们可以修改已提交题的评分字段。
- 题库导航编辑与删除需要先离开活动会话，且会提示对未完成练习/考试的处理；不与该会话同时编辑。
- 上述 AI/墨迹字段边界来自代码审阅，没有新增独立 AI/墨迹 UI 测试。若产品要求在提交后编辑这些非评分字段也必须回显到已冻结的历史记录，需另行定义历史记录语义后再测试；本轮不改变该口径。

## Fresh 离线完整验收

针对代码提交 f0fa5bff363feb13cbcef51b429ceaac24079522，以 main@34c9287ce3a6653ee578f5608893fb9519dcedeb 为基线，用 JDK 21、Gradle 8.7、Fresh + Offline 执行：

    JAVA_HOME=D:\Android\jdk21\jdk-21.0.13.1+2
    ANDROID_HOME=D:\Android\SDK
    ANDROID_SDK_ROOT=D:\Android\SDK
    pwsh -NoLogo -NoProfile -File V:\scripts\run-local-gates.ps1 -SourceRoot V:\ -BaseRef 34c9287ce3a6653ee578f5608893fb9519dcedeb -Fresh -Offline

- 15/15 门禁通过，Fresh 耗时 562.09 秒；无门禁失败。
- 总计 853 项：852 通过、0 失败、0 错误、1 条既有条件跳过。各模块测试 XML 本轮均重新写入，reusedXml=0，测试任务复用列表为空。
- Parser 回归 73/73；Database migration、Compose/Desktop 测试、Native Android 测试、双变体 lint、Native Debug/Release 构建、Desktop JAR 均通过。
- 门禁状态与实际测试计数：[Fresh 状态](../../.reports/drafts/refactor-validation/20261128-235127-14ee3e/status.json) · [测试统计](../../.reports/drafts/refactor-validation/20261128-235127-14ee3e/tests.txt)。
- Packaging 为 NotRequested；本地构建不代表物理设备安装、升级/卸载或发行签名验收。

## 仍未完成的验收边界

- P5 仍缺脱敏且 question 表非空的真实旧库副本；未执行真实内容迁移和双端字段对照，且本轮没有读取用户真实数据库。
- 物理设备、hosted CI、Windows 安装/升级/卸载、发行签名与在线 AI/MinerU/WebDAV E2E 仍未验证。
- 仅本地提交、整套离线 Fresh 通过；未推送、未发布。本地通过不替代上述真实环境验收。
