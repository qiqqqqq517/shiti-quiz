# 晴空蓝主题实施计划

> **执行说明：** 本计划由当前任务内联执行；实现步骤遵循测试先行并逐步验证。

**目标：** 在共享 Compose Android/Windows 界面与当前 Android 原生界面中落地晴空蓝浅色/深色语义色板，同时保留已有主题模式与四种主题色设置。

**架构：** 扩展共享 Compose 的 `desktopColorScheme()`，为 Material 3 明确设置主色、容器色、文字、表面、描边和状态色；将同一组核心浅色/深色值映射到 Android 原生 `ShitiColors` 和 `ShitiQuizTheme`。不改页面布局、数据逻辑或持久化键。

**技术栈：** Kotlin 1.9.24、Compose Multiplatform 1.6.11、Material 3、Kotlin Test。

---

## 文件范围

- `apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/settings/DesktopAppearance.kt`：共享浅色/深色语义色方案，保留已有模式解析和强调色选择。
- `apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/settings/DesktopAppearanceTest.kt`：验证完整主题关键值、模式回退和交互文字对比度。
- `apps/android/app/src/native/java/com/shiti/quiz/ui/theme/Tokens.kt`：更新 Android 原生主题 token，收敛半透明表面并明确状态色。
- `apps/android/app/src/native/java/com/shiti/quiz/ui/theme/Theme.kt`：把 Android 原生 Material 3 ColorScheme 映射到相同语义值。
- `apps/android/app/src/native/java/com/shiti/quiz/ui/screens/BankListScreen.kt`、`BankReviewScreen.kt`、`ui/components/QuestionImageComponents.kt`：将少量硬编码半透明白色表面接入主题 token，确保深色模式跟随色板。

## Task 1：先扩展共享主题回归测试

- [x] 在 `DesktopAppearanceTest` 增加浅色/深色方案具体色值断言和所有强调色/容器文字对比测试。
- [x] 运行 `:composeApp:desktopTest`，确认新增色板断言先对旧实现失败；补齐颜色方案后回归通过。

## Task 2：实现共享 Material 3 语义色板

- [x] 保留主题模式回退与蓝、绿、紫、橙强调色；完整填充 Material 3 表面、文字、容器、描边和状态色。
- [x] 运行 `:composeApp:desktopTest` 与 `:composeApp:compileKotlinDesktop`；通过后再构建 Android 与桌面宿主。

## Task 3：同步 Android 原生主题 token

- [x] 统一原生 `BrandPrimary`、背景、表面、文字、选中态、状态色及 Material 3 容器；不透明色层替换旧玻璃层。
- [x] 将残留硬编码的半透明白色卡片接入主题 token，避免深色模式显示成发白覆盖层。
- [x] 执行 `:composeApp:allTests`、`:composeApp:desktopTest`、`:desktopApp:compileKotlin` 与 `:app:assembleNativeDebug`；设备/模拟器列表为空，未做实机视觉验收。

## 自检

- 检查计划中每个改动都对应晴空蓝主题需求；不修改页面布局、设置键、业务流程或 Web 历史界面。
- 使用现有工作树执行，不运行 `git clean`、重置、暂存或提交操作；只编辑本计划列出的主题与测试文件。
- 最终报告明确区分已通过的自动化测试与尚未进行的设备视觉验收。
