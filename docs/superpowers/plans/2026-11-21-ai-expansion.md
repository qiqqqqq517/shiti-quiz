# 拾题 AI 功能扩展实施计划

> **For agentic workers:** 采用并行子任务实施，并在共享接口、集成与最终验收处复核。每个任务通过复现缺失行为的测试后实现。

**Goal:** 完成 Android/Windows 的题库批量 AI 增强、学习辅导及 Windows 单题 AI 闭环。

**Architecture:** 共享 `:shared:ai` 复用现有协议和网络策略；共享 Compose 面板注入服务与平台配置。Android 沿用已有仓库与 Keystore；Windows 使用 SQLDelight 单题快照更新及 DPAPI 凭据存储。

**Tech Stack:** Kotlin 1.9.24、Compose Multiplatform、OkHttp 4.12、coroutines、org.json、SQLDelight 2.0.2、JUnit/Robolectric、Windows DPAPI。

## 工作区保护

- [x] 对可能触及的当前文件建立 `.reports/ai-expansion-2026-11-21/baseline.zip` 和 SHA-256 清单。
- [x] 建立 `codex/ai-expansion-2026-11-21` 分支，保留全部已有未提交修改。
- [x] 核实只构建 Android/Windows，不修改历史 Web；本轮不自动提交、安装到个人设备或发布。

## 共享接口约定

`AiProfile(apiBaseUrl: String, apiKey: String, modelName: String, timeoutSeconds: Int = 60)`；`AiProfileStore.load/save/clear`；`AiEnhancementTask.ANALYSIS/METADATA/REVIEW`。

`AiQuestionSuggestion(original: Question, proposed: Question, note: String, needsReview: Boolean, canApply: Boolean)`；`AiCoachingResult(hints: List<String>, errorCause: String, reviewAdvice: String, warning: String, needsReview: Boolean)`。

`AiFeatureService` 使用 suspend 方法：`testConnection(profile)`、`analyze(profile, question, userAnswer)`、`followUp(profile, question, userAnswer, initialAnalysis, analysisDraft, conversation, message)`、`suggest(profile, questions, task)`、`coach(profile, question, userAnswer)`、`variants(profile, question, count)`；默认实现为 `DefaultAiFeatureService`。既有单题分析与追问结果类型保持原名。

## 任务 1：共享 AI 服务

**Files:** 新增 `apps/android/shared/ai/`；迁移原 `app/src/native/java/com/shiti/quiz/ai/`；修改 `settings.gradle.kts`。

- [ ] 为批量元数据、提示/错因、变式题、未知 ID/无效结构、HTTP 与取消创建本地服务行为测试，运行并确认缺失行为。
- [ ] 建立模块并保留原客户端 API，增加上列服务接口与结构化校验；所有新任务限制输出长度、保留图片/完形能力边界。
- [ ] 取消传递至实际 OkHttp Call；用户输入/HTTP 错误不会触发无界重复请求。
- [ ] 执行 `:shared:ai:desktopTest`，验收新请求与错误路径。

## 任务 2：共享 Compose 界面与 Windows 入口

**Files:** `composeApp/.../ai/AiBankToolsPanel.kt`、`AiLearningCoachPanel.kt`、`AiSingleQuestionPanel.kt`、`AiSettingsPanel.kt`、`composeApp/.../App.kt` 及依赖配置。

- [ ] 先验证任务状态在取消、切题和部分失败时的预期行为。
- [ ] 实现共享面板：分批/选择/重试/原值建议对照；分层提示按需揭晓；变式题预览保存；单题分析与追问草稿和已有解析覆盖确认。
- [ ] Windows 导航和题库/练习/设置注入服务，不在考试作答时提供答案类 AI 操作。
- [ ] 执行 `:composeApp:desktopTest :desktopApp:compileKotlin`，确保现有练习计分测试继续通过。

## 任务 3：Android 接线

**Files:** `app/build.gradle.kts`、原生 `ui/screens/BankDetailScreen.kt`、`PracticeScreen.kt`、新配置适配文件、`state/QuizRepository.kt` 与定向测试。

- [ ] 用旧快照拒绝、同库其他题保持不变的测试验证写入边界。
- [ ] 通过 `AiProfileStore` adapter 沿用原配置/Keystore，题库详情接入共享批量面板，练习接入辅导面板。
- [ ] 采纳前检查当前题目，变式题另存新题库，保留原生练习的选项映射及现有 AI 行为。
- [ ] 执行原生定向测试和 `:app:assembleNativeDebug`。

## 任务 4：数据与 Windows 凭据

**Files:** `shared/data/.../QuestionBankStore.kt`、`QuizDatabase.sq`、数据测试；`desktopApp/.../DesktopAiProfileStore.kt`、`Main.kt`、桌面凭据测试。

- [ ] 新增测试调用 `updateQuestionIfUnchanged(bankId, expected, replacement)`，确认接口缺失；覆盖跨库同 ID、内容变化与其他题保护。
- [ ] 在事务中比较完整 expected，更新单行 payload 并增加 version，检查未保存/失败路径。
- [ ] 使用临时文件和随机测试值验证当前用户 DPAPI 加/解密、损坏密文、清除与非敏感配置往返；凭据不出现在明文文件。
- [ ] 执行数据与桌面测试、SQLDelight migration 校验。

## 任务 5：集成与交付

- [ ] `:shared:core:allTests :shared:data:allTests :shared:ai:desktopTest :composeApp:allTests :desktopApp:test :app:testNativeDebugUnitTest`。
- [ ] `:app:assembleNativeDebug :app:lintNativeDebug :desktopApp:createDistributable :desktopApp:packageMsi`。
- [ ] 用本地模拟 AI 及可用的界面检查入口、取消、逐题采纳和变式题保存；回归解析器样例。
- [ ] 更新 README/工程说明与本轮验证报告，记录实际测试数、产物路径和真实模型未验证范围。
