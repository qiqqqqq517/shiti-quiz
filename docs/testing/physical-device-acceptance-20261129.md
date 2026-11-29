# 2026-11-29 真机与最终组合验收记录

受测产品提交：`62e403fd055cc828359d907a440c2023c497fce3`。日期采用 Asia/Shanghai。

**结论：本轮真机限定流程与最终组合本地矩阵通过；全量正式验收仍未放行。** Android 成功文件往返、历史真实非空旧库 P5、精确最终源的 hosted CI、真实在线服务及 Windows 可信签名仍有独立缺口。Windows 输入桌面已从早前不可用恢复，当前正在独占、隔离数据下补做实际交互，结果另附。

## 本地组合与修复

Native 缺文件选择器回归先保存 test-only 检查点 `0206ddc74248b3504dc5260baf51c11c98d49a70`，再以 `a132270c020a2be2e8c983f3fc378a2531b44f4a` 修复。真实屏幕 RED 的 4 例中，缺少 OPEN/CREATE 和 Security 拒绝三例失败，正常打开、取消对照通过。有效 RED 见 [red-ui-v4 XML](../../.reports/drafts/physical-device-acceptance-20261129/red-ui-v4/xml/TEST-com.shiti.quiz.ui.screens.DocumentPickerAvailabilityTest.xml)。

新增 helper 只捕获 ActivityNotFoundException、SecurityException，分别提示并返回 false；IllegalStateException 和 CancellationException 继续传播。11 个 Native 文档启动入口均改用该 helper。导出启动失败清除 pendingExportBytes；WebDAV 保留下载文件和继续保存入口。此处不把旧 WebDAV 外层的宽捕获宣称为全链取消异常传播保证。

[定向 GREEN](../../.reports/drafts/physical-device-acceptance-20261129/green-picker-v1/result.json) 为 helper 5/5、真实屏幕 4/4。该定向运行启动 HEAD 为 test-only 提交，生产修复当时位于工作树；独立复核确认相同文件字节进入 a132270c，最终组合 Fresh 又覆盖这些用例。

Web 简答题保存 AI 解析曾重复刷新练习进度 updatedAt。独立 RED/GREEN 后，保留默认 persistProgress=true，仅 AI 保存后重绘传 false；正常揭晓和自评仍持久化，未放宽严格进度比较。审查后仅将产品、用例和证据文档三个 Web 文件快进整合至最终组合提交；Native 源未变化。见 [Web TDD 记录](web-short-analysis-progress-20261129.tdd.md) 和 [主工作区 Web25 回执](../../.reports/drafts/physical-device-acceptance-20261129/web25-combined-root/result.json)。

## 最终 Fresh 与独立复算

| 受测提交 | 完整门禁 | 实际 XML 测试 | 耗时 |
|---|---:|---|---:|
| a132270c | 16/16 | 881 总、880 过、1 skip、0 failure/error | 698.32 秒 |
| 62e403f | 16/16 | 881 总、880 过、1 skip、0 failure/error | 656.01 秒 |

两轮均启用 Fresh、Offline、Packaging，固定项目 JDK21、Gradle 8.7 与现有 WiX，不通过删缓存、跳任务或更换项目版本获得通过。最终独立复算覆盖 153 份 XML、1,115 个源码指纹、18 个历史文件及五个最终产物；实际 testcase、suite 声明、模块与总汇总一致。唯一既有 skip 为 LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting，不计为通过。

最终 run 为 20261129-130658-55deec。入口与证据：[最终矩阵回执](../../.reports/drafts/physical-device-acceptance-20261129/matrix-combined/fresh-verification.json)、[状态](../../.reports/drafts/refactor-validation/20261129-130658-55deec/status.json)、[冻结源](../../.reports/drafts/physical-device-acceptance-20261129/matrix-combined/source-freeze-green.json)。另一代理独立解析和重新计算，而非仅重跑父验证器，得到相同结果。

主工作区 Web25 为 25/25、exit 0，25 例 blockedRequests/pageErrors/mockViolations 均为空；仅 loopback 与 mock，不代表真实在线 AI 验收。当前主树 harness 原始字节指纹以本轮冻结和回执为准，未用旧 worktree 的换行字节代替。

## Redmi 真机实际执行

设备为 Redmi Note 11T Pro+（22041216UC）、Android 14/API34、ADB 序列号 JFKJRC89T87XXOJJ、主用户 0。最初不存在拾题包，属于本轮全新安装；不是既有历史用户升级 P5。原交付 0.9.23/code230 已安装，设备端 APK SHA 与原交付匹配。

1. 原交付点击数据管理“导入题库”实际闪退。现场证明用户 0 的 DocumentsUI installed=false，OPEN_DOCUMENT、GET_CONTENT、CREATE_DOCUMENT 均无 handler；崩溃为未捕获 ActivityNotFoundException。原始 [诊断](../../.reports/drafts/physical-device-acceptance-20261129/picker-diagnosis.json) 和 [崩溃日志](../../.reports/drafts/physical-device-acceptance-20261129/app-crash.txt) 保留。
2. 通过粘贴解析保存两个明确合成题为 shiti-physical-20261129；练习一对一错并收藏一题。保存后记录为 2 题、对 1 错 1、50%；错题与收藏各 1。强制停止后冷启动，记录仍在。
3. 开始两题考试，答第一题后强制停止；冷启动首页显示“返回考试 / 已答 1 / 2”，原 C 选择保留。答第二题后交卷，得分 50/100。再次冷启动，学习记录有练习、考试两条，错题 2、收藏 1；逐题详情展示实际所选与正确答案。
4. 先升级 Native 修复候选，再升级最终组合 APK。两次均 install -r --user 0，同证书、不卸载、不清数据；每次设备 APK SHA 精确匹配候选。最终手机安装的 APK SHA 为 `2698f6a22934c9f2bbe7e20c7a7abd0066b105daf8b8d8ef141abaaf541a84d8`。
5. 系统缺失状态保持不变。有效缺选择器探针共 9 次，覆盖数据备份导入、完整导出、重复导入、内容文件导入、PDF 选择、Excel 模板保存、真实勾选后的选中导出，并在最终 APK 再测导入、导出。每次动作前均确认三类 resolver 仍为空；动作后应用保持同 PID、页面仍可用、该 PID 无新 FATAL EXCEPTION。原导入、模板与有效选中导出的即时截图已人工核对中文提示。
6. 最终 APK 重新冷启动后，2 条记录、2 道错题、1 道收藏及 2 题题库仍在。完成后停留首页。没有读取本轮之外的真实用户库，没有清数据、卸载或恢复系统包。

[真机汇总](../../.reports/drafts/physical-device-acceptance-20261129/physical-summary.json) 包含 UI 断言、截图/XML 指纹、有效探针与明确排除的无效证据；[最终升级回执](../../.reports/drafts/physical-device-acceptance-20261129/candidate-combined-62e403f/upgrade-result.json) 绑定最终 APK。成功打开选择器、实际读取/保存文件及手机 ZIP 往返尚未完成；未擅自恢复系统组件。

## 量具修正留痕

首次证书脚本只识别旧 apksigner 的 Signer #1 输出，新版使用 V2 Signer，因而在手机写入前拒绝。修正解析后重新验证原件和候选的证书一致，再允许升级；该次属于量具拒绝，不是产品失败。

第一次选中导出测试点击题库行取消了默认全选，按钮未启用，不能作为选择器启动覆盖。随后两次不满足预期的 guard 尝试也排除，不当作通过；原始记录中 deviceTapAttempted 的两条归因以本节和后续有效动作日志为准。最终增加“实际至少一库被勾选”的明确前置条件；[空选择阴性对照](../../.reports/drafts/physical-device-acceptance-20261129/selected-export-empty-negative-result.json) 在任何导出按钮点击前拒绝，[真实勾选](../../.reports/drafts/physical-device-acceptance-20261129/export-selection-enabled.json) 后的 [v2 探针](../../.reports/drafts/physical-device-acceptance-20261129/picker-selected-export-fixed-v2-probe.json) 和即时 Toast 截图才计入有效覆盖。有效 v2 失败后返回数据管理页；先前“保留选择对话框”的观测发生在未选中且未触发导出的无效尝试。详见 [量具纠正清单](../../.reports/drafts/physical-device-acceptance-20261129/measurement-corrections.json)。

## 用户提供的真实 CSV

两份原 CSV 保持不变。独立统计与生产 parser 对齐：毛概 759 题，马原 790 题，合计 1,549 题；全部有答案，1,547 题有非空解析，生产 parser warning 为 0。源 CSV 实际共有 1,550 条数据记录，其中马原末条题干为空；不得把记录行数说成题数。

绑定原 final5 共享生产 JAR 的解析 → 新建专属库 → 直接读/JSON/ZIP 导出 → 第二 JVM 重开，1,549×25 字段值及题库结构逐项相等；25 字段破坏、空对空和零匹配反例均被拒绝，独立 56 项检查通过。详见 [真实内容生产链报告](../../.reports/drafts/external-acceptance-20261129/real-csv-product/REPORT.md) 与 [独立源统计](../../.reports/drafts/external-acceptance-20261129/real-csv/csv-intake-stats.json)。

此结果不等于历史用户非空旧库 P5、Android/Windows GUI 导入或新安装包全量放行。源内容有 3 组相同题干但答案不同、两处选项字母不连续；答案仍引用现存选项，原文件未被擅自“修正”。零 parser warning 不能用作知识答案正确性的证明。

## Windows 与尚缺条件

最新 [桌面和签名预检](../../.reports/drafts/physical-device-acceptance-20261129/final-environment.json) 已实际 OpenInputDesktop=true、foreground 非零；早前 error 5 不再作为当前阻断。桌面交互交由独占全新数据目录的工作线执行，结果后补；窗口可见不等于业务交互已通过。

| 未验事项 | 仍缺的具体输入或证据 |
|---|---|
| 手机成功文件往返 | 启用/恢复可处理文档意图的系统文件应用；此前恢复未获确认，本轮未修改系统包 |
| P5 / 同旧记录双端 | 合法脱敏、具有真实非空 question 与已有学习记录的一致性旧库副本；新 CSV 或合成题不能替代 |
| hosted CI | 精确最终源/tree 的 run、jobs、XML 和 artifacts；本轮不推送、不建 PR、不触发远端流水线 |
| 真实在线 AI / WebDAV / MinerU | 指定隔离账户与授权额度，以及实际端到端回执；既有 MinerU done 后的 CDN TLS 下载失败仍未形成 App 解码闭环 |
| Windows 可信签名与时间戳 | 可信代码签名证书/服务和时间戳授权；新 EXE/MSI 实测均 NotSigned，无 signer 或 timestamp 证书 |

旧 final5b 安装/升级/卸载已有隔离证据，不笼统改写为“从未验收”；最终新 Windows 候选的该生命周期没有因旧证据而自动通过。

## 当前候选产物

五个产物已复制到独立目录并重算指纹：[最终候选清单](../../.reports/drafts/physical-device-acceptance-20261129/candidate-combined-62e403f/stage.json)。原 Native 候选、历史交付与历史失败证据均保留。本轮 a132270c 修复候选与 62e403f 最终候选的 APK ZIP 成员内容逐字节相同；压缩包级 SHA 仍各自绑定，不能混用。

| 候选 | 字节数 | SHA-256 |
|---|---:|---|
| [Android release APK](../../.reports/drafts/physical-device-acceptance-20261129/candidate-combined-62e403f/app-native-release.apk) | 11,211,456 | 2698f6a22934c9f2bbe7e20c7a7abd0066b105daf8b8d8ef141abaaf541a84d8 |
| [Windows EXE](../../.reports/drafts/physical-device-acceptance-20261129/candidate-combined-62e403f/ShitiQuiz-0.9.23.exe) | 85,126,656 | 1fddbfac2ccddb196c39ded9ba1af06199aa16436ca70d51ccde01021ab828fc |
| [Windows MSI](../../.reports/drafts/physical-device-acceptance-20261129/candidate-combined-62e403f/ShitiQuiz-0.9.23.msi) | 84,442,985 | a8b118f0b193103df3f9ed836eef910beb50fe5a6a0eb0a0e95eb9c02ca75a1a |

候选是本地审查产物，不是已正式发布版本；Windows 两个候选尚无可信签名。本轮没有 push、Release、远端分支创建或发布操作。

## 自评（不作为放行判据）

| 维度 | 分数 | 证据与改进 |
|---|---:|---|
| 准确性 | 4/5 | XML、源码、候选和真机回执均有独立对拍；无效多选探针明确剔除。源题知识正确性仍不在证明范围。 |
| 完整性 | 3/5 | 本轮物理限定流程与本地矩阵完成，但 P5、手机成功文件往返、精确源 hosted CI、真实在线链和可信签名尚缺，不能称全量闭环。 |
| 清晰性 | 4/5 | 已把真实内容、新建库、旧库和实际 UI 的证明边界分开；底层证据较多，以本报告和机器汇总为入口。 |
| 可操作性 | 4/5 | 最终 APK 已在手机，候选清单、复算入口和逐项缺条件可直接检查；外部账户、旧库与签名仍需负责人提供。 |
| 简洁性 | 4/5 | 主结果与原始证据分层；保留量具纠正和完整哈希会增加篇幅，但便于追责复核。 |

平均 3.8/5。优先补齐：合法脱敏非空旧库及同一旧记录；获准恢复手机文档处理能力后完成实际文件往返；取得精确源 CI、隔离在线服务和可信签名所需条件。完整性低分源于这些已列出的实质缺口，补齐并实测后才可提高，不通过措辞调整提升。当前客观缺口已披露，自评不代替负责人的正式验收判断。
