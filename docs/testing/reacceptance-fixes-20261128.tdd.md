# 最新独立再验收缺陷修复证据（2026-11-28）

> 状态：五项缺陷的本地修复与验证已完成：Fresh **15/15**，**849 项中 848 通过、1 条件跳过**，零失败/错误；独立原始证据复核与保全对拍均通过。修复保留在本地分支，未合入 main、未推送发布；本文不是全量真实环境验收或可发布声明。

## 来源、范围与决策

本轮依据 [main@55ab7ba 的独立再验收报告](<D:/shiti-reaccept-20261128-1602/.reports/independent-reacceptance/ACCEPTANCE_REPORT.md>)。原报告结论为 NOT ACCEPTED：已有 15/15 本地门禁通过，但独立探针发现两项 P1 与三项 P2。本轮不改写该历史结论，也不将旧测试结果当作新实现的证据。

用户已确认五项本地修复、批次数 **1–999** 的产品上界，以及本地 RED/GREEN 检查点提交；不推送、不发布。当前分支 `fix/reacceptance-20261128`，主工作树通过 `V:` 短路径串行验证，沿用 Gradle 8.7、JDK 21、4 GiB 堆、2 worker，不安装新依赖或清理缓存绕过失败。

## 用户行为与测试保证

| 项目 | 需要保证的行为 | 回归目标 | 状态 |
| --- | --- | --- | --- |
| P1 保存退出 | 实际 COMMIT 失败时不报告成功、不清空会话；解除故障后可用同一记录 ID 重试，重启只读到一条记录；完成与替换也不丢旧会话 | Android [PracticeExitAndIdentityRegressionTest](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeExitAndIdentityRegressionTest.kt) | 有效 RED：原 8 项中 6 失败（含下行身份项）；补非末尾完成对照后 GREEN 9/9 |
| P1 会话身份 | 初始无限批次、跨题库分隔符、随机追加及删除/恢复后追加中，每次出现有独立会话身份；答案、题目与来源在持久读回后仍对应 | 同上 | 恢复题池后的追加 RED 命中旧键复用；同类 GREEN 9/9 |
| P1 破坏性转换与纯进度 | 导入、追加、更新、替换、删除、跨库 AI 修改、错题打开先检查结算；失败保留原题库/会话；普通及背题纯进度失败恢复旧值或 absent 状态 | [PracticeDestructiveTransitionTest](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeDestructiveTransitionTest.kt)、[PracticeProgressOnlyExitTest](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeProgressOnlyExitTest.kt) | 转换有效 RED 原 10 项/7 失败；补跨库 AI 后 GREEN 11/11；纯进度补充 3/3 |
| P2 阅读 JSON | 有效空白、Unicode 转义、单项数组与判断 JSON 可评分；空项、未知项、非字符串、非法语法或尾缀整组拒绝；普通读取兼容旧编码的受限 raw 控制字符，不放宽临时参考 | Core [AnswerEvaluatorTest](../../apps/android/shared/core/src/desktopTest/kotlin/com/shiti/quiz/core/study/AnswerEvaluatorTest.kt)、[ReadingAnswerCompatibilityTest](../../apps/android/shared/core/src/desktopTest/kotlin/com/shiti/quiz/core/study/ReadingAnswerCompatibilityTest.kt) | RED 23/2 失败；编码往返 RED 24/1 失败；GREEN 24/24；字面旧 wire RED 2/1 失败、GREEN 2/2 |
| P2 AI 匹配答案 | 只在匹配子题的选项键边界规范化大小写，保留重复答案与缺失槽位；多答案、未知选项与严格生成缺答案仍拒绝 | AI [AiFeatureServiceTest](../../apps/android/shared/ai/src/desktopTest/kotlin/com/shiti/quiz/ai/AiFeatureServiceTest.kt) | RED 45/1 失败；GREEN 45/45 |
| P2 批次数 | 保存、旧设置、续练元数据、有限/无限工厂、初始/下一批和远端续题请求统一有界；最大值可用，即时模式仍只取一题 | [Android PracticeBatchLimitTest](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeBatchLimitTest.kt)、[Compose PracticeBatchLimitTest](../../apps/android/composeApp/src/desktopTest/kotlin/com/shiti/quiz/compose/study/PracticeBatchLimitTest.kt) | Compose RED 8/7 失败、GREEN 8/8；Android RED 4/4 失败、GREEN 4/4 |

## 检查点与实跑记录

原始日志、结果 JSON 和新生成 XML 位于 [.reports/drafts/reacceptance-fixes-20261128](../../.reports/drafts/reacceptance-fixes-20261128/)。单元测试使用本工程既有 JUnit/kotlin.test/Robolectric 与环回 Fake AI，不引入另一测试框架。

- `0283b1a`：批次上界测试检查点。`python .reports/drafts/reacceptance-fixes-20261128/run_validation.py red-compose compose`，8 项、7 失败、0 错误、0 跳过。保护器在超过 1000 次解析器调用时主动终止，因此没有执行或分配 99,999,999 个题目。
- `9e15f40`：阅读 JSON 与 AI 答案测试检查点。`red-core core` 为 23 项、2 失败；`red-ai-valid ai` 为 45 项、1 失败，均为预期业务断言。
- Android 首次 `red-android-batch` 止于测试夹具 `AssertNotNull` 导入错误；首次 AI `red-ai` 止于 JUnit `should be void`。修正为正确导入与显式 `Unit`；这些夹具失败不计业务 RED。
- `red-android-valid` 止于 P2 正在拆分的 JSON 解码器编译错误，没有 XML，不计 P1 的业务 RED。
- `a71b4bd`：Android 测试检查点；`red-android-valid2` 实跑 12 项、10 失败。其删除后追加用例斩掉唯一来源，未真实追加，故该单项信号撤回，不能作为键复用证据；其他五项 P1 与四项批次失败有效。
- `fcf3b8f`：在斩题后恢复同一来源，再断言追加数为 2。`red-android-restored-source android` 为 P1 8 项/6 失败、批次 4 项/4 失败；该次删除/恢复后追加明确命中 `a removed occurrence identity cannot be recycled within the same session`，而非前置夹具失败。
- `0e115c4`：独立静态复核指出严格解码器与旧编码器控制字符协议不齐，先新增 U+0000–U+001F 内部控制字符往返回归。`red-control-roundtrip core` 为 24 项/1 失败，仅新增往返项失败于 U+0000；修正编码器后 `green-core-roundtrip core` 为 24/24，`green-ai-final ai` 为 45/45。严格解码校验未放宽。
- `green-compose compose` 为 8/8；续练测试另加强“编码即有界”和“显式篡改的旧元数据读回仍有界”两项断言，未删除原恢复保证。
- `be30f20`：新建旧 wire 兼容测试，直接用旧编码 wire 字面量而非新 encoder 生成输入。`red-legacy-wire core-compat` 为 2 项/1 失败：普通读取无法还原旧 raw 控制字符；原有 n/t/r/引号/反斜杠转义控制组通过。该回归要求普通读取受限兼容，临时参考仍拒绝非法 JSON。
- `f4cef52`：AI 匹配规范化 GREEN 检查点；`3bffcf3`：Compose 与共享批次上界 GREEN 检查点；`e6ee680`：严格阅读 JSON 与受限旧 wire 兼容 GREEN 检查点，最终定向 `green-legacy-wire` 2/2、`green-core-compatible` 24/24。
- `1fbc3bd`：破坏性转换测试检查点。首次 `red-destructive-transitions` 夹具错误地要求 pending 排空后的 flush 仍失败；改为核验真实失败 COMMIT 计数后，`red-destructive-transitions-valid` 为 10 项/7 个业务失败。原夹具失败保留，但不计业务 RED。之后补跨库 AI 故障与三个纯进度用例。
- 首次 `green-android-complete android` 为 26 项/1 失败：完成重试用例在重启后错误要求末尾游标为 2，而既有契约应回绕到 0。独立对照基线与原末段回绕回归后，仅修正测试预期，并补非末尾应持久为 2 的独立对照、失败后游标仍为 1 与身份保持断言；没有为通过该测试修改生产回绕规则。
- `bc6164f`：P1 与 Android 批次 GREEN 检查点。`python .reports/drafts/reacceptance-fixes-20261128/run_validation.py green-android-complete-v2 android` 实跑 **27/27**（退出及身份 9、破坏性转换 11、纯进度 3、批次 4），零失败、错误、跳过，8.73 秒。此前已验证的有效业务 RED 保留在当前分支历史。

## 实现与兼容边界

- 活动练习的出现身份使用会话 UUID 与单调出现编号，不由题库/题目文本拼接；删除题目后不重用出现编号。已存 BANK/GROUP/FILTER 顺序游标协议保持不变。
- `saveSequentialProgressForPracticeExit()` 返回是否适用顺序进度，不等于实际保存成功；新同步结算端口返回真实 `commitContent` 结果，失败恢复游标并保留同记录 ID、原会话与作答供重试。
- 会清空或替换练习的题库操作先检查结算结果，之后才执行资产、内容或会话变更。用户明确执行“清空本地数据”仍保留主动丢弃语义，不作为隐式保存退出路径。
- JSON 临时参考沿用既有外围 `String.trim` 输入归一化，再完整严格解码并校验每一 token，不能过滤无效项或从非法 JSON 回退到普通答案解析。普通旧答案读取的 raw 控制字符兼容不进入该通道。多选集合语义与排序序列语义保持区分。
- 严格性针对归一化后的 JSON 数组及 token，不宣称原始文本逐字节符合 RFC 外围空白规则。[既有 trim 入口](<../../apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/study/AnswerEvaluator.kt#L195-L199>)未在本轮改变；外围 NBSP 等 Unicode 空白尚未另做定向运行测试。数组内部的[解码器空白规则](<../../apps/android/shared/core/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/core/importer/model/StrictJsonStringArray.kt#L5-L9>)只接受 JSON 的四种空白。
- AI 的大小写规范化限定匹配题选项键，不改写阅读填空/简答文本，不放宽严格选项成员校验。
- 批次上界来自用户批准的产品约束，不是性能压测结论；不声称已经量化极大输入的全量成本。

## 最终本地验证

受测检查点 **`bc6164f153ae09c75a2950f58fe84807e4aaf996`**；比较基准为 `main@55ab7ba9ee291040c826cbcff3129cbb612d47fd`。Fresh run **`20261128-202209-f7be35`** 整体 `Passed`、`failure=null`、runner 退出码 0，**15/15 门禁通过**，门禁耗时 531.2 秒。真实命令为：

```powershell
pwsh -NoLogo -NoProfile -File V:\scripts\run-local-gates.ps1 -SourceRoot V:\ -BaseRef 55ab7ba9ee291040c826cbcff3129cbb612d47fd -Fresh -Offline
```

[完整状态](<../../.reports/drafts/refactor-validation/20261128-202209-f7be35/status.json>)与[runner 结果](<../../.reports/drafts/reacceptance-fixes-20261128/fresh-result.json>)互相绑定；使用既有门禁脚本，未改为另一源根、未清缓存或跳过失败目标。Packaging 为 `NotRequested`。

### 测试与源码对拍

| 模块 | 总数 | 通过 | 失败/错误 | 跳过 | 新 XML |
| --- | ---: | ---: | --- | ---: | ---: |
| shared/application | 5 | 5 | 0/0 | 0 | 1 |
| shared/importer | 39 | 39 | 0/0 | 0 | 7 |
| shared/core | 35 | 35 | 0/0 | 0 | 5 |
| shared/data | 107 | 107 | 0/0 | 0 | 18 |
| shared/ai | 45 | 45 | 0/0 | 0 | 1 |
| shared/cloud | 14 | 14 | 0/0 | 0 | 2 |
| composeApp | 177 | 177 | 0/0 | 0 | 40 |
| desktopApp | 7 | 7 | 0/0 | 0 | 3 |
| app（Robolectric/JVM） | 420 | 419 | 0/0 | 1 | 70 |
| **合计** | **849** | **848** | **0/0** | **1** | **147** |

唯一跳过仍为既有 `LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting`，由 `LATEX_COMPARISON_ENABLED` 条件触发，不算通过。独立解析器回归另计 **73/73**，不混入上表；见[解析器日志](<../../.reports/drafts/refactor-validation/20261128-202209-f7be35/10-Parser-regression.log>)。

[源码冻结清单](<../../.reports/drafts/reacceptance-fixes-20261128/fresh-source-manifest.json>)覆盖 `apps/`、`scripts/`、`test/` 范围 1,098 项文件。[独立重计回执](<../../.reports/drafts/reacceptance-fixes-20261128/fresh-independent-audit.json>)的 18 项检查全部通过：整体成功终态、runner/run/预期 HEAD 与源根一致、固定 15 门禁名与状态正确、147 份 XML 均在运行时间范围内、实际 testcase 节点与声明/汇总相符、没有复用测试任务、源码前后字节不变且规范化后匹配受测提交。原始日志也另扫复用标记，结果为空；[归档 XML](<../../.reports/drafts/reacceptance-fixes-20261128/verified-xml/>)逐份登记 SHA-256。该证明依赖整个运行及归档期间无其他 Gradle 任务，实际由 lead 串行执行；不是对全部外部输入的持续监控。

### 核验器自证

独立静态复核发现旧核验器没有要求整体成功终态或关联 runner，存在“门禁记录已通过而整轮失败仍可能判绿”的量具缺口。保留[旧核验器](<../../.reports/drafts/reacceptance-fixes-20261128/audit_fresh.original.py>)，以其真实谓词做隔离单元对照：[RED](<../../.reports/drafts/reacceptance-fixes-20261128/audit-identity-red.log>) 为 16 项/11 个预期失败；补齐终态、runner、唯一 run、预期 HEAD、源根、门禁名与时间校验后，[GREEN](<../../.reports/drafts/reacceptance-fixes-20261128/audit-identity-green.log>) 为 **16/16**。这 16 项是核验工具测试，不计入产品 849 项。核验器变更仅在受忽略证据目录，不改受测产品源码。

### 本轮构建产物

| 产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| [Debug APK](<../../apps/android/app/build/outputs/apk/native/debug/app-native-debug.apk>) | 34027210 | `C5ED3596D1BE0A892A9BE4E18799F94502537CB063FB78067B267727D306679B` |
| [Release APK（仅构建产物）](<../../apps/android/app/build/outputs/apk/native/release/app-native-release.apk>) | 11208976 | `E25ACC4F1C4DB893CE600AFF1BAED59EC1D072562C6177FE8CD778E6D81D783A` |
| [Desktop JAR](<../../apps/android/desktopApp/build/libs/desktopApp.jar>) | 63888 | `53AE0D070D71DD76F93687FB811C96ABD2FCCB830D381518AAA0B403F998B109` |

双变体 Lint、Debug/Release APK 与 Desktop JAR 构建通过；不将 JAR 等同安装包，不将 Release 构建等同已完成发行签名验收。

### 独立复核与本轮结论

[最终原始证据独立复核](<../../.reports/drafts/reacceptance-fixes-20261128/independent-review.md>)结论为 **本地证据 PASS**。复核者另用自己的 Python/XML 统计代码重计 147 份 XML、849 个 testcase，逐份 SHA 与归档清单及当前 build 原 XML 147/147 一致；1,098 项源码 SHA 与文件集合一致，固定 15 门禁及运行身份准确。13 份原始日志中九个预期测试任务确实执行，无测试任务复用；解析器两份清单各有 73 个唯一且通过的 case ID。

因此，本轮五项缺陷的**本地实现、定向回归、完整 Fresh、原始证据交叉复核与保全均已完成**。受测后只有本文与文档索引变更，产品源码仍对应 `bc6164f`；所有 RED/GREEN 检查点保留在当前修复分支历史。该证据复核没有另跑外部独立探针，不应混称整个项目已经零缺陷验收；最新修复未自动合入 main、未推送发布。

原始日志、XML 和核验回执保留在本机受忽略的证据目录，不随 Git 克隆自动分发；跨机审阅时须另行保全这些证据，不能只拿测试总数替代原文。


## 保全与仍未验项目

- [最终保全回执](<../../.reports/drafts/reacceptance-fixes-20261128/preservation-after.json>)确认：其他 5 个工作树的 HEAD、status、逻辑 index 与逐文件指纹，发布目录的 17 个现存文件、stash 清单和 `main` 均与修复前完全一致。未合并回主分支、未推送、未发布。
- P5 仍缺 **question 非空的脱敏真实历史库**。合成夹具、空库和原 schema 基线不能代替内容迁移与双端字段对照。
- 物理真机、hosted CI、Windows 安装/升级/卸载、签名发布与在线 AI/MinerU/WebDAV E2E 不由本地测试替代；本轮不推送、不发布。
- 覆盖率未重新测量，不把通过项数解释为达到 80% 覆盖率。
