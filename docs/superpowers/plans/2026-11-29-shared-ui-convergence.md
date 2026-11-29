# 双端 UI 渐进收敛路线 · 2026-11-29

本轮只读调查并新增本文；未改源码、未构建／运行测试、未接触手机或真实数据库、未提交。性能／交互改动正并行进行，实施时以合入后的符号为准。下列“新增”文件均为后续建议，不代表已实现。

## 现状：已经共享什么，仍耦合在哪里

- [app 构建配置](../../../apps/android/app/build.gradle.kts#L137) 已依赖 composeApp 与 shared 模块；[BankDetailScreen](../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/BankDetailScreen.kt)／[PracticeScreen][a-practice] 已复用共享 AI 面板。题目模型、InkGeometry、判题、导入、数据与应用查询已有 shared 实现，应沿用。
- Android [AppRoute][a-route]／[ShitiAppShell][a-shell] 是 MainTab、rememberSaveable 返回栈与手机／平板导航；[共享 App][c-app] 是 AppPage、history、桌面导航和会话关闭拦截。先收敛内容组件，保留两个壳，不把 Android 根入口直接替换为 ShitiSharedApp。
- [composeApp 构建配置](../../../apps/android/composeApp/build.gradle.kts) 的业务 UI 位于 jvmAndAndroidMain；[PlatformServices][platform] 含 java.io.File，桌面公式 actual 含 AWT。近期复用该源集，不声称可以直接搬进 commonMain／支持 iOS。原生 [主题](../../../apps/android/app/src/native/java/com/shiti/quiz/ui/theme/Theme.kt) 与共享 [ShitiDesign](../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/ui/ShitiDesign.kt) 仍独立，本路线不先合并全局皮肤／导航。

## 七批实施与验收

新增共享文件统一放在 apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/ 下。每批均先提取公开的 state + callbacks／slot 内容，再接两端调用方；不让共享组件读取 native 单例。

### 1. 关于

- **首改入口／调用方：** 从 [App 的 AboutWorkspace][c-app] 提取新增 info/AboutContent.kt；AppPage.About 与 [AboutScreen][a-about] 调用，native 仍由 MainTab.About 进入。
- **保留适配：** 平台名、版本、许可／隐私说明及返回 action 由宿主传入；Android 的 GPL-3.0 说明与返回设置保留，不能套用桌面“Windows 桌面端”文案。
- **验收：** 两端文案与版本准确；Android 系统返回／页内返回、桌面面包屑正常；窄屏、大字号、深浅色不截断。此批只抽本页所需卡片。

### 2. 标准格式

- **首改入口／调用方：** 从 [StandardFormatWorkspace][c-app] 提取新增 importer/StandardFormatContent.kt；[StandardImportFormatScreen][a-format] 和 AppPage.Format 共用规则与示例，文档目录／导出按钮由 slot 注入。
- **保留适配：** Android 原页包含四份离线 Markdown、文档互链／锚点、BackHandler、SAF CreateDocument 与内置 XLSX 复制，均留 native adapter；桌面保留 SelectionContainer，文件导出沿用 [DesktopPlatformServices](../../../apps/android/desktopApp/src/main/kotlin/com/shiti/quiz/desktop/DesktopPlatformServices.kt)。桌面增加离线文档须另接资源来源，不能用其短示例覆盖 Android 全页。
- **验收：** Android 断网打开四文档、跳锚点再返回、导出模板字节与内置资源相同；取消不报成功，失败可重试。桌面示例可复制；双文件答案、多空／备选答案及图片占位说明不丢。

### 3. 记录详情

- **首改入口／调用方：** 从 [RecordsWorkspace][c-records] 的 selected 分支提取新增 records/RecordDetailContent.kt，输入 core StudyRecord／读取状态、筛选与重试／返回 callbacks，文字和只读媒体用 slot。调用方是该 workspace 与 [RecordDetailScreen][a-records]；两端记录入口不换。
- **保留适配：** 两端已有 [GetStudyRecord][queries]。Android 当前 [readRecordDetail](../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/RecordDetailAdapter.kt) 会经 [StudyRecordAdapters](../../../apps/android/app/src/native/java/com/shiti/quiz/state/StudyRecordAdapters.kt) 转 native 模型；本页切换后直接传 core 记录，旧 adapter 在其他消费者退出前保留。此批 Android slot 仍用 MathText／QuestionImagesBlock；桌面删除与再练继续由宿主处理。
- **验收：** 异常／未找到／旧记录无逐题明细三态分开且可重试；主观题不计自动错题，多空／阅读子题、分值 null 与 0、来源／分组不丢。改删当前题后历史详情不变，再练只用仍存在的最新题。延用 [StudyRecordUiAdapterTest](../../../apps/android/app/src/testNative/java/com/shiti/quiz/ui/screens/StudyRecordUiAdapterTest.kt)／[RecordsReadFailureUiTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/records/RecordsReadFailureUiTest.kt)。

### 4. 外观偏好

- **首改入口／调用方：** 让 [AppearanceSettings][c-appearance] 接收 state + callbacks，移出 StudyStore／revision 读取；由 [SettingsWorkspace](../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/settings/SettingsWorkspace.kt) 与 [AppearancePreferenceScreen][a-me] 装配。先共用题干／选项字号、动效行，再接主题能力。
- **保留适配：** Android 继续 QuizRepository → [QuizSettingsController](../../../apps/android/app/src/native/java/com/shiti/quiz/state/QuizSettingsController.kt) → AndroidSettingsStore；图标切换、拾题模式／启动图、平板导航、手机批注、紧凑选项保留平台扩展区。桌面三态主题与 desktop_accent_color 保留桌面扩展区，不能把 dark_theme_enabled Boolean 当作三态，也不改备份键。
- **验收：** 重进页／重启后字号与动效保持并在题目生效；保存失败反馈保留；桌面跟随系统正常，Android 图标副作用仍执行；完整备份往返保留设置。延用 [DesktopAppearanceTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/settings/DesktopAppearanceTest.kt)。

### 5. MathText／KaTeX adapter

- **首改入口／调用方：** 在 [QuestionText][c-text] 前增加公开文字渲染 contract／CompositionLocal，参数含文本、Modifier、TextStyle、颜色、字重、maxLines／overflow。Android 在 ShitiAppShell 提供桥接至 [KaTeX MathText](../../../apps/android/app/src/katex/java/com/shiti/quiz/ui/components/MathText.kt)，桌面保持默认；先接批 3 与题目组件，再接练习／考试。禁止 composeApp 反向依赖 app。
- **保留适配：** [Android FormulaBitmap](../../../apps/android/composeApp/src/androidMain/kotlin/com/shiti/quiz/compose/text/FormulaBitmap.android.kt) 当前直接返回 null，直接替换会丢 KaTeX。保留 [MathRichText](../../../apps/android/app/src/katex/java/com/shiti/quiz/ui/text/MathRichText.kt)、[MathWebView](../../../apps/android/app/src/katex/java/com/shiti/quiz/ui/text/MathWebView.kt) 与 [池／高度缓存](../../../apps/android/app/src/katex/java/com/shiti/quiz/ui/text/MathRenderEngine.kt) 的离线资源、测高、generation 防串、释放与失败原文兜底；[app 的源集选择](../../../apps/android/app/build.gradle.kts#L8) 保留 katex／ratex 比较包／lite，桌面 [JLaTeXMath actual](../../../apps/android/composeApp/src/desktopMain/kotlin/com/shiti/quiz/compose/text/FormulaBitmap.desktop.kt) 独立。
- **验收：** 同一夹具覆盖行内／独立公式、中文混排、长／坏公式、窄宽重排、深色／字号变化；读屏原文完整，切题不串高度，失败不空白且不吞点击。延用 [MathRichTextTest](../../../apps/android/app/src/testKatex/java/com/shiti/quiz/ui/text/MathRichTextTest.kt)／[FormulaBitmapTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/text/FormulaBitmapTest.kt)，不要求不同引擎像素相同。

### 6. 墨迹 adapter

- **首改入口／调用方：** 从 [QuestionMedia][c-media] 的媒体／InkRegion 接缝抽 adapter，输入 question、bankId、出现身份、只读／编辑能力、anchor，保存返回显式结果。先接批 3 只读详情，再供练习 slot 使用；Android 注入 [QuestionInkController／questionInkLayer][a-ink]，桌面保留 QuestionInkDraft + pointerInput。
- **保留适配：** 已共享 [InkModels／InkGeometry](../../../apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/importer/model/InkModels.kt)，不改坐标／anchor／容量协议。Android MotionEvent／触笔、ON_STOP、延迟保存与 [PendingQuestionInkSaves][pending-ink] 留平台；桌面 [草稿缓存](../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/media/QuestionInkDraft.kt) 与 updateQuestionIfUnchanged 留宿主。native onSave 是 Boolean，QuestionMedia 是 Unit + 异常，必须桥接失败，不能返回就 markSaved。
- **验收：** 写／擦／撤销／重做、旧整卡与分区 anchor、尺寸变化定位；切题仍写旧题，失败保留 dirty 可重试，后台／离页不丢草稿，退出受失败阻止，只读历史不写库。延用 [QuestionInkControllerTest](../../../apps/android/app/src/testNative/java/com/shiti/quiz/ui/components/QuestionInkControllerTest.kt)、[AndroidInkExitWiringRegressionTest](../../../apps/android/app/src/testNative/java/com/shiti/quiz/state/AndroidInkExitWiringRegressionTest.kt)／[QuestionInkDraftTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/media/QuestionInkDraftTest.kt)。

### 7. 核心练习：先内容，再协调器

- **首改入口／调用方：** 从 [PracticeScreen][a-practice] 活动题卡和 [SharedStudyPage][c-study] 答题分支提取新增 study/PracticeContent.kt，输入 UiState + 答案／提交／翻题／完成／退出事件，复用 [StudyAnswerEditor](../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/StudyAnswerEditor.kt)，公式／媒体走批 5、6。先接单题，再批量、背题、无限随机；MainTab.Practice／AppPage.Practice 仍调各自宿主。
- **保留适配：** Android QuizRepository／StudySessionController、桌面 [StudySession][c-session]／PracticeContinuation／RandomPracticeOwner 先包成各自 presenter，不同时启动两套会话。来源定位、快速编辑、滑动／读屏、自动下一题意图和窗口关闭留宿主；协调器合并另开批，考试草稿／SubmitExam／计时自动交卷随后再迁。
- **验收：** 所有题型、跨库分组、查看解析不误触自动下一题、已提交题禁止快速编辑、退出只记已提交题；顺序／背题继续、末尾回绕、随机重复身份、批次 1–999，以及失败重试不重复记录／错题次数。延用 [PracticeExitAndIdentityRegressionTest](../../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeExitAndIdentityRegressionTest.kt)、[PracticeQuickEditPersistenceFailureTest](../../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeQuickEditPersistenceFailureTest.kt)／[StudyCloseFailureUiTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/study/StudyCloseFailureUiTest.kt)、[RandomExitPersistenceUiTest](../../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/study/RandomExitPersistenceUiTest.kt)。

## 保存与快照合同：不能随 UI 替换

1. **落盘确认后才离开。** [native persistPracticeNow／persistCatalogNow][a-repo] 依据 commitContent 真值；[StudySessionController][a-session] 完成／退出先 flush 墨迹，失败回滚普通／背题游标且不 reset 会话。saveSequentialProgressForPracticeExit 只更新内存，其 Boolean 不是持久化成功。普通学习写可合并，退出／替换／破坏性转换的提交屏障保留。
2. **历史记录不是当前题投影。** [core StudyRecord](../../../apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/StudyRecord.kt) 含 Question、答案、可判分性、分值与来源快照；[submitAt／replaceQuestion][c-session] 不重算已提交 results。[RecordsWorkspace][c-records] 仅再练取当前题，详情不能随 catalog 刷新覆盖历史题目或把无明细视作答错。
3. **身份／游标不改协议。** native 出现键是会话 UUID + 单调 occurrence，不换成 question.id／列表下标；BANK／GROUP／FILTER、普通／背题、部分退出／完成回绕保持。桌面部分记录重试沿用稳定 ID，settle 仅在持久化成功后置 finished。
4. **草稿不能提前清空。** 保存失败保留 native 控制器和 PendingQuestionInkSaves、桌面 dirty；不把 flush 移入 onDispose 后立即导航。窗口关闭仍等 [desktop Main](../../../apps/android/desktopApp/src/main/kotlin/com/shiti/quiz/desktop/Main.kt) → App → SharedStudyPage 的 onSessionCloseCompleted。
5. **不迁库、不改 wire。** 保留旧记录与 JSON／ZIP 兼容；[BackupSnapshotTest](../../../apps/android/shared/data/src/desktopTest/kotlin/com/shiti/quiz/data/BackupSnapshotTest.kt) 明确并发编辑时导出须来自同一数据库版本，UI 不另拼 catalog／记录绕过快照与恢复事务。

所列测试均为后续门禁，本轮未运行。每批使用离线夹具，再以临时桌面目录／隔离 Android 测试数据核对 UI；两端均接入且验收通过后才删重复内容，平台 adapter 可长期保留。全局皮肤／导航改造、性能优化、真库操作不夹带进迁移批次。

[a-route]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/app/AppRoute.kt
[a-shell]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/app/ShitiAppShell.kt
[a-about]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/AboutScreen.kt
[a-format]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/StandardImportFormatScreen.kt
[a-records]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/RecordDetailScreen.kt
[a-me]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/MeScreen.kt
[a-practice]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/screens/PracticeScreen.kt
[a-ink]: ../../../apps/android/app/src/native/java/com/shiti/quiz/ui/components/QuestionInkAnnotations.kt
[a-session]: ../../../apps/android/app/src/native/java/com/shiti/quiz/state/StudySessionController.kt
[a-repo]: ../../../apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt
[pending-ink]: ../../../apps/android/app/src/native/java/com/shiti/quiz/state/PendingQuestionInkSaves.kt
[c-app]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt
[c-records]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/records/RecordsWorkspace.kt
[c-appearance]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/settings/AppearanceSettings.kt
[c-text]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/text/QuestionText.kt
[c-media]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/media/QuestionMedia.kt
[c-study]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/SharedStudyPage.kt
[c-session]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/study/StudySession.kt
[queries]: ../../../apps/android/shared/application/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/application/StudyQueries.kt
[platform]: ../../../apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/platform/PlatformServices.kt
