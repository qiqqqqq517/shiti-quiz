# 第二轮审查问题修复计划

**目标：** 按用户后续“WEB 端不制作”的要求，修复本轮 Android 和桌面端的 7 项问题，并通过行为回归验证；保持当前应用身份及用户已有工作区改动，不执行提交、安装或发布。

**方案：** Android 导入保留图片关系和资源身份并限制实际读取字节；数据库使用一致快照及跨题库复合主键；桌面评分按题目记录一次，判题拒绝无法识别的答案。

**技术栈：** JavaScript、Node.js、Playwright、Kotlin、Compose、SQLDelight、JUnit、Robolectric。

## 1. 已取消：独立 Web 开发

用户明确排除 Web 后，已停止此项，并把本轮触及的 `apps/web/app.js`、两个 Web 测试及 `test/web-session/session.test.cjs`、`test/web-ai-practice/cases.cjs` 精确恢复到本轮开始时的基线。5 个文件的 SHA-256 均与基线相同。项目此前已有的 Web 文件和修改保留；本轮 Web 并发问题不计为已交付修复。

## 2. 原生导入

- [x] DOCX 回归覆盖 `Target` 在 `Id` 前及带命名空间前缀的关系；ZIP 回归覆盖 `assets/a/image.png`、`assets/b/image.png`；流读取回归覆盖未知大小和上限外一字节。
- [x] 用 XML 解析关系，保留资源完整路径身份；文件读取以实际字节数限制为准，并在超限时返回清晰失败。
- [x] 运行新增及既有原生导入测试，确认有效 DOCX 图片、500/501 ZIP 边界及代码文本保真。

## 3. 快照与数据库

- [x] 复现同 ID 题库更新与旧快照同步交错，验证题目行和 `legacy_state.banks` 一致；验证两个题库可保存相同题目 ID。
- [x] 排队时捕获同一代完整快照；数据库按 `(bank_id, id)` 唯一，提供现有 v1 数据库的迁移，并保持事务回滚行为。
- [x] 运行 Android 镜像测试、SQLDelight desktop 事务和 schema migration 验证；补齐笔迹和覆盖恢复的镜像触发。

## 4. 桌面答题

- [x] 在 `AnswerEvaluatorTest.kt` 加入非法答案、混合有效/非法 token、超出题目选项和合法判断同义词测试，确认旧逻辑错误。
- [x] 桌面答题记录按题目索引去重，提交后保持反馈、禁用重复提交；主观题不计入自动判分分母，测试重复提交和多题独立计数。
- [x] 修正共享判题：所有 objective token 必须合法，标准答案和作答不能归一化为空集合后相等；保留 A–Z 真实选项及无文字选项图片题，异常参考答案在原生组卷前排除。

## 5. 集成与完成标准

- [x] 缺陷回归先确认失败后通过，未用修改预期掩盖缺陷；桌面计分状态另有去重与多题行为单测。
- [x] 运行 `:app:testNativeDebugUnitTest :app:assembleNativeDebug`、三个共享/Compose desktop 测试、`:desktopApp:compileKotlin`、schema migration 验证、解析器外部回归和 Android Lint。
- [x] 修正实际 Kotlin 编译任务的源集排除，避免本地和共享模型重复；修正 API 27 主题属性的 Android 8.0 资源兼容错误。
- [x] 复核本轮差异、生成修复记录及准确测试统计，明确真机/真实服务/Release 验收边界。

证据目录为 `.reports/audit-fixes-round2-2026-11-21/`。旧品牌升级迁移是条件风险，不在本轮改变 `applicationId` 或导入旧存储；此处保留当前独立应用身份。
