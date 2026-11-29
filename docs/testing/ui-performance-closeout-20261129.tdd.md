# UI 性能与交互优化本地收尾 · 2026-11-29

受测产品提交：`3988601a0017c98185b92f55f5d135e3bf16c7d1`；比较基线：`2abb90b16e6b463ccbff43457e448336a55724b2`。日期采用 Asia/Shanghai。

本轮源码收口与完整本地矩阵通过，已生成并冻结 Android 0.9.23/code230 与 Windows 0.9.23 候选；完整正式验收仍为 `fullAcceptancePassed=false`。本轮未操作手机、真实用户数据库、在线服务、远端 CI 或安装生命周期，未推送或发布。

## 变更与提交

- `33707dd`：收口原 53 个性能与交互文件及七批后续 UI 收敛路线。包含学习/错题收藏/记录后台读取，Android 180ms 搜索防抖与懒列表，切题回顶，桌面独立滚动条、统一按钮、学习快捷键和显隐反馈。
- `a6074b2`：三项问题的有效 RED 测试检查点。
- `3988601`：三项最小修复与待发布说明；下面完整 Fresh 在该提交、干净工作树上执行。最后的报告提交只增加本文，不改变受测产品源。

[七批 UI 收敛路线](../superpowers/plans/2026-11-29-shared-ui-convergence.md)仍为后续计划：关于、标准格式、记录详情、外观偏好、公式 adapter、墨迹 adapter、核心练习内容均未在本轮开始迁移。导航、保存协调器及备份 wire 不在本轮改动范围。

## 三项修复与有效 RED/GREEN

| 用户行为 | 缺陷与最小修复 | 回归证据 |
| --- | --- | --- |
| 输入新关键词或离开搜索页，旧扫描及时停止 | 搜索入口、题库与每题检查取消；真实任务将协程上下文 ensureActive 接入引擎，保留版本与发布保护 | QuestionSearchTaskTest 使用真实默认 search，在读取第 8 题时取消；RED 仍访问 64 题，GREEN 停在 8。未取消对照访问 64 题并返回 64 结果 |
| 从题底答题卡点选当前题时返回题顶 | 同 index 显式 scrollTo(0)；异题沿用原位置变化 effect | PracticeAnswerSheetScrollTest 在真实 PracticeScreen 滚动，点击实际答题卡与当前题号，动效开/关均 RED 后 GREEN；题号和 sessionKey 不变 |
| 聚焦收藏按钮后按 Enter 只执行收藏 | 页面快捷键由 preview 改为子控件优先的 bubble onKeyEvent；保留输入框、AI、弹层 guards 与修饰键规则 | StudyKeyboardUiTest 对多选题只选 A、焦点移到真实收藏按钮并按 Enter；RED 出现错误判题，GREEN 收藏落盘、错题为空且仍可提交。既有页面键、文本输入、答题卡/考试确认 Escape 测试均保留并通过 |

有效 [RED-03](../../.reports/drafts/ui-closeout-20261129/red-03/receipt.json)为 15 项、11 通过/4 目标失败/0 错误/0 跳过；同目标 [GREEN-01](../../.reports/drafts/ui-closeout-20261129/green-01/receipt.json)为 15/15。两阶段测试源码不变，分别 662 项源清单在各自运行前后无变化。确定性取消测试不等于 Default 多线程压力测试；Robolectric 页面回归不等于物理真机体验。

RED-01 因测试缺 import 与 getApplication 泛型用法错误未编译，不记为缺陷 RED；RED-02 的焦点断言随后收紧为真实错误提示与错题状态，RED-03为最终有效口径。所有失败日志和 XML 均保留。

## 完整 Fresh + Offline + Packaging

固定 JDK 21.0.13.1、Gradle 8.7、API34、Compose 1.6.11、4 GiB Gradle 堆/2 worker、Y: 短路径，以及 `WIX_PATH=D:/DevCaches/tools/wix-3.14.1`；未升级工具链、删除缓存或跳过任务。

```powershell
pwsh -NoLogo -NoProfile -File Y:/scripts/run-local-gates.ps1 -SourceRoot Y:/ -BaseRef 2abb90b16e6b463ccbff43457e448336a55724b2 -Fresh -Offline -Packaging
```

运行 `20261129-214812-dca205`，21:48:12–22:01:00，768.05 秒；[runner 状态](../../.reports/drafts/refactor-validation/20261129-214812-dca205/status.json)为 16/16 Passed，包装器退出 0。[冻结源、XML 与回执](../../.reports/drafts/ui-closeout-20261129/fresh-packaging-01/receipt.json)覆盖 662 个 apps/android、scripts、docs 下 Git 列表文件；不含根目录 CHANGELOG、ignored 文件或整仓全部内容。

| 模块 | 总项 | 通过 | 跳过 | 新 XML |
| --- | ---: | ---: | ---: | ---: |
| shared/application | 5 | 5 | 0 | 1 |
| shared/importer | 39 | 39 | 0 | 7 |
| shared/core | 37 | 37 | 0 | 6 |
| shared/data | 107 | 107 | 0 | 18 |
| shared/ai | 45 | 45 | 0 | 1 |
| shared/cloud | 14 | 14 | 0 | 2 |
| composeApp | 200 | 200 | 0 | 46 |
| desktopApp | 7 | 7 | 0 | 3 |
| app nativeDebug | 459 | 458 | 1 | 77 |
| 合计 | 913 | 912 | 1 | 161 |

全部模块失败/错误均为 0，reusedXml=0、reusedTestTasks=[]。唯一既有条件跳过为 LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting，普通变体 LATEX_COMPARISON_ENABLED=false，不计通过。解析器 73/73、84 样本文件完整性、SQLDelight 迁移、边界/卫生、双变体 Lint/APK、Desktop JAR 与 EXE/MSI 均通过。

双变体 Lint 均 0 Error/Fatal：nativeDebug 为 36 Warning/26 Information，nativeRelease 为 34 Warning/26 Information。未采集覆盖率、帧率或真实设备性能；Kotlin/AGP 兼容与 Gradle 弃用提示保留。

## 候选产物与验收边界

[候选清单](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/candidate.json)保留五个复制产物、签名日志、版本信息及整个本轮 Compose 打包中间证据 ZIP。所有哈希均在最后一次 Gradle 打包后采集并复算。

| 产物 | 字节 | SHA-256 |
| --- | ---: | --- |
| [Android Release](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/Shiti-Quiz-v0.9.23-native-release.apk) | 11232536 | `352b85a9524495d2b19491aeb806555aa07af8055ac4b4a55a8bca3a7f196237` |
| [Android Debug](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/Android-debug-0.9.23.apk) | 34139246 | `49bfc8f742aa772e38cab3b8622b37b0fd4ff41cae5b171d72cfb0d3c9a4e89b` |
| [Windows EXE](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/ShitiQuiz-0.9.23.exe) | 85360128 | `f4e1de9066803ffe42cc28284e1b62af5c67e4afb9b512f0c7e0caa899b264bb` |
| [Windows MSI](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/ShitiQuiz-0.9.23.msi) | 84676460 | `afe76d3a76c0202ae37fbdd808f76bb4377e25f3275aeb487c619208b16a3f37` |
| [Desktop JAR](../../.reports/drafts/ui-closeout-20261129/candidate-3988601a/desktopApp.jar) | 63888 | `ac4f8768df4831cff9156848d0151c26df0d4c879e472d38a82d2d7af4afe8be` |

Android Release 的 apksigner verify 通过，版本 0.9.23/code230，证书 SHA-256为 `77311ab12f330061b4b03a237cf3b1ff14703eb37542840953317d78dec80f68`；另与归档 0.9.22 Release [核对签名连续性](../../.reports/drafts/ui-closeout-20261129/android-certificate-continuity.json)，证书完全相同且旧 APK SHA 未变，只证明签名兼容，不代替设备升级行为。Windows EXE/MSI 均 NotSigned，无签名或时间戳证书。安装包表内 ProductVersion=0.9.23、UpgradeCode={4F3229D3-5582-3D05-820E-A3B0CCA84A56}，身份正确不代表覆盖升级行为已验。

[最终离线载荷对拍](../../.reports/drafts/ui-closeout-20261129/payload-verification-02.json)通过：EXE/MSI 各 211 个路径，58 个映射 JAR/CFG classpath 条目、3 个 native 文件（含 DLL checksum 文本）和 147 个运行时文件逐项相等；MainKt 仅存在于指定 mainJar，launcher 与 .package 字节一致。所有数据与本轮实际 packageExe/packageMsi 映射、当前 source JAR、tmp/skiko 和运行时对拍，不采用旧 app-image。两个 package/libs 临时目录已由打包流程移除，明确记为 notRetained，未声称已对这些不存在的临时文件做字节比较。

Skiko 运行时 JAR 重包导致两包的哈希文件名不同；仅在全部 ZIP entry 名字及内容 SHA 对拍通过后，按同一原始 source JAR 身份规范化跨包比较。各包自己的完整路径集合、CFG 属性/JavaOptions/入口/classpath 仍精确验证。原始 cfg 字节确实不同，不登记为原字节相等。

首次 [payload-verification-01](../../.reports/drafts/ui-closeout-20261129/payload-verification-01.json)因新量具假定一源一目标，未识别 Skiko 的 jar/dll/dll.sha256/icudtl 多目标记录而拒绝；该失败保留。核对实际格式后修正量具，不改产品。修正后 [3 阳性＋16 篡改阴性](../../.reports/drafts/ui-closeout-20261129/payload-guard-check-02.json)全部符合预期，覆盖空/重复/截断映射、错误目录、额外/缺失 native 目标与 CFG 主类/classpath/版本等。

[独立证据复核](../../.reports/drafts/ui-closeout-20261129/independent-closeout-review.json)逐项复算 RED/GREEN 与完整矩阵的实际 testcase、suite/audit/runner、源码路径与字节、五个原件及五个候选副本、签名/版本和实际提取载荷，无不符。载荷复算没有执行或导入原作者核验器：58 个原始 source 身份、每包 57 个普通 JAR 的完整 SHA、Skiko 的 2 个剩余 ZIP 成员与原 source 移出 3 个 native 后的完整集合、147 个 runtime 及 CFG 均独立重读验证。该结论只覆盖本轮本地证据，不包含安装行为。

P5 仍需合法脱敏且包含真实题目与历史答卷的旧库一致性副本；vivo验收保持停止；精确候选的Windows非空GUI与安装/升级/卸载、真实AI/WebDAV/MinerU、Hosted CI和可信Windows签名仍未完成。既有历史局部验收保留，不以本轮结果追溯改写，也不由本地矩阵替代全量正式验收。
