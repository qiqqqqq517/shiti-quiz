# 重构剩余验收与设备报告修复（2026-11-29）

本轮接续[最终实施方案](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md)和[上一轮快照审计](practice-catalog-snapshot-audit-20261128.tdd.md)。开始时 main 为 78ab4591d3cc0ca493088cd1ca301ae7d8ef0f62，工作树干净。本轮修复设备报告与构建证据门禁，并按 A2 将三个公共图文模型/规则文件原字节移回 core、收窄 AI/cloud 依赖。没有改变这些规则的实现、包名或持久化协议；未读取真实题目/凭据、推送或发布。

## 当前结论

**本轮可执行的本地验收通过；完整正式验收仍保留下面列明的外部缺口。** 最终受测 `4649617` 的 Fresh + Offline + Packaging 为 16/16 门禁、857 项中 856 通过/0 失败/0 错误/1 条件跳过，149 份全新 XML，620.61 秒；源码、最终五类产物已独立对拍。设备报告零例缺陷、F7 哈希采集时点和 A2 模型归属偏差均完成有效 RED/GREEN；Python 守卫 27/27、F7 控制流 22/22、Git/边界夹具 50/50。最终 APK 的隔离导航与当前桌面整包启动/退出冒烟通过；不把它们扩大为真实非空历史数据或全套线上交付。

整体正式验收仍保留 P5：当前默认 Windows v1 真实库的 question、question_bank、legacy_state 均为 0；空库不满足真实非空历史内容升级与双端字段对照。物理真机、hosted CI 与在线服务结果也不由模拟器或本地矩阵替代。Windows 安装/升级/卸载按最终方案“范围外事项”继续列为后续独立验收。

## 用户行为与证据映射

| 需要保证的行为 | 测试/实现 | 本轮证据 |
| --- | --- | --- |
| 设备检查不能只打印 passed，而在 CI 留下 0 用例 | [Instrumentation](../../apps/android/app/src/androidTestNative/java/com/shiti/quiz/state/QuizRepositoryCloudRestoreSafetyInstrumentation.kt) 与 [原 15 项检查](../../apps/android/app/src/androidTestNative/java/com/shiti/quiz/state/QuizRepositoryCloudRestoreSafetyTest.kt) | 修复前真实 connected 退出 0，但 JUnit tests=0、UTP SKIPPED；修复后 XML 含 15 个具名 testcase，失败/错误/跳过均 0 |
| 每项检查都有同一名称、序号及总数的开始/结束事件，setup 失败仍向上失败 | [CloudRestoreJvmTest](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/CloudRestoreJvmTest.kt) | 缺 onCaseStarted/onCaseFinished 参数的编译期 RED；实现后原 2 项和新增 2 项共 4/4 GREEN |
| 空、0 例、损坏、伪造计数、失败、错误、跳过或重复身份不能视为通过 | [核验器](../../scripts/verify-android-instrumentation.py) 与 [27 项自证](../../scripts/tests/test_android_instrumentation_evidence.py) | 测试先行：27 个方法含子例 59 个失败断言；实现后 27/27；原真实零例 XML 仍以退出码 1 拒绝，15 例 XML 退出码 0 |
| hosted CI 的 connected 步骤必须检查真实 XML | [CI](../../.github/workflows/android-quality.yml) | connected 后运行核验器，另在共享测试 job 执行核验器自证；这里只验证本地与配置，不声称 hosted 运行通过 |
| 最终 APK/JAR 指纹不能早于后续打包重建 | [本地门禁](../../scripts/run-local-gates.ps1)与[执行型夹具](../../scripts/tests/test_local_gates.py) | 同长度 JAR A→B、打包后缺 JAR、改写后打包非零三项有效 RED；移动采集到全部 Gradle 任务之后，同目标含既有缺工具项 4/4 GREEN |
| 文档反映已归一化的学习状态与实际维护步骤 | [架构说明](../universal/架构说明.md)、[维护手册](../universal/维护手册.md)、[贡献指南](../../CONTRIBUTING.md) | 区分 learning_* 与仍存在的 legacy 设置；补新增模块接通、R1–R4、精确暂存、实际比较基线、签名与安装边界 |

检查点为 a29d3ee（测试先行及有效 RED）→ 4d8ef29（逐例上报与核验器 GREEN）。所有 15 个原安全检查保持原名与原断言；runAll() 默认无观察者的 JVM 调用兼容，新增回调仅用于设备报告。运行器移到同一 androidTestNative 包内独立文件，未放入 main/native 产品源集。

## 实际验证命令与日志

环境为 JDK 21.0.13.1、Gradle 8.7、既有 API 34 编译 SDK；设备端为 API 36 x86_64 Google APIs，独立 AVD ShitiAcceptance36 / emulator-5580。仅使用已安装系统镜像，不操作物理设备。模拟器数据位于本轮受忽略证据目录。

    gradlew.bat --project-dir V:/apps/android :app:testNativeDebugUnitTest --tests com.shiti.quiz.state.CloudRestoreJvmTest --offline --console=plain
    gradlew.bat --project-dir V:/apps/android :app:connectedNativeDebugAndroidTest --offline --console=plain
    python -B scripts/verify-android-instrumentation.py --results .reports/drafts/remaining-acceptance-20261129/device-green
    python -B -m unittest discover -s scripts/tests -p test_android_instrumentation_evidence.py -v

[本轮原始目录](../../.reports/drafts/remaining-acceptance-20261129/)保留 observer RED/GREEN 日志、核验器 RED/GREEN 日志和 device-red/device-green XML；核验器只读取 XML，不改写被验结果。新核验器以单次 connected 结果目录为输入，0 表示有效通过，1 表示证据不合格，2 表示参数或读取错误。 原始日志、XML、模拟器与构建物保存在本机受忽略目录，不随文档提交进入 Git；[最终本地交叉核验回执](../../.reports/drafts/remaining-acceptance-20261129/final-local-verification.json)集中核对源码、产物、整包、签名及数据保全，放行范围仅为当前可执行的本地验收。

首轮 connected --offline 在用例执行前因缺 UTP 31.5.2 依赖失败；移除 offline 解析既有版本依赖后才发现上述 0 例缺陷。原软件 Vulkan 模拟器曾在检查完成后以宿主退出码 3221225477 结束，禁 Vulkan 的 SwiftShader 重启后取得 15/15 GREEN；不把宿主退出归因于 App。

## Fresh、打包与应用冒烟

设备运行器 GREEN 为 4d8ef2987ee0626ae418e301a2f7b89982200562，F7 修复受测为 f213cf65e6fddd70769ca301d121b9be9e4db6c5；最终 A2 布局受测提交为 46496173a4b557fd8d4a95312a2a647f972b4850。比较范围为开始时 main@78ab459。该范围只代表本轮增量审阅，不补造历史 P4 基线。整轮同一源根 V: 映射当前工作树，4 GiB Gradle 堆、2 worker、串行运行，不清缓存或跳过失败任务。

    python .reports/drafts/remaining-acceptance-20261129/validate_matrix.py freeze
    pwsh -NoLogo -NoProfile -File V:/scripts/run-local-gates.ps1 -SourceRoot V:/ -BaseRef 78ab4591d3cc0ca493088cd1ca301ae7d8ef0f62 -Fresh -Offline -Packaging

首轮完整运行 `20261129-003035-181210` 整体为 **Failed**：前 13 个门禁通过，Windows-packages 阶段的 jpackage 无法解析 light.exe 版本，未将后续未执行项计为通过。该轮 148 份新 XML 与失败状态独立保留在[失败归档](../../.reports/drafts/remaining-acceptance-20261129/failed-fresh-preservation.json)，其中测试总数 855，854 通过、0 失败、0 错误、1 条件跳过；测试通过不改变整轮失败结论。

直接调整 PATH 和 --no-daemon 仍复现版本识别失败。核对当前 Compose 1.6.11 插件实现后，为完整重跑显式设置 `$env:WIX_PATH = 'D:/DevCaches/tools/wix-3.14.1'`，并将该目录加入当前 PATH；该目录 candle/light 均为 3.14.1.8722，可实际执行。插件会将选中的 WiX 目录置于 jpackage 子进程 PATH 首位。独立 EXE/MSI/createDistributable 三目标已成功，完整 Fresh 重跑的最终状态另列，不改写首轮失败。未升级工具链或删除原缓存。

### 独立核验拦截与 F7 修复

第二轮 `20261129-004814-394407` 的 runner 退出 0、16/16 门禁 Passed，但独立验收仍为 **REJECTED**。Windows 打包在 Fresh 模式重建了 JAR：大小仍为 63888 字节，清单 SHA 为 `49f6f04e93da1a80373088583e154fff5c23d504b7791d45f1ef05a0a05588de`，最终文件为 `9da1db2969c8e6005c8aac1495773273437faa35abfc8d326f03ba7fe4f1f123`；其他四类产物匹配。[错配回执](../../.reports/drafts/remaining-acceptance-20261129/verification-artifact-mismatch.json)与[148 XML 保全清单](../../.reports/drafts/remaining-acceptance-20261129/rejected-retry-preservation.json)独立保留，不改写旧 status 或旧 manifest。

新增测试使用真实 PowerShell 门禁和隔离的 stub Gradle，按实际打包调用将同一路径 JAR 从同长度 A 改成不同 SHA 的 B，重新读取文件对拍；另覆盖打包返回 0 却删除 JAR，以及改写 JAR 后返回非零。首次运行只因既有夹具将 CRLF 规范化而触发源字节守卫，不计有效 RED；改用逐字节 copy 后，三项均在目标断言失败，原缺工具用例通过。随后仅将 Artifact-evidence 移到 Windows-packages 后，所有哈希均在最后一次 Gradle 调用完成后采集；五类产物 SHA/大小和门禁严格顺序的独立核验均保留。

检查点为 `12e3f47`（三项有效 RED）→ `f213cf6`（最小顺序修复，原目标 4/4 GREEN）；原始日志为[有效 RED](../../.reports/drafts/remaining-acceptance-20261129/packaging-evidence-red-valid.log)和[同目标 GREEN](../../.reports/drafts/remaining-acceptance-20261129/packaging-evidence-green.log)。stub 产物只证明控制流，不作为产品构建或安装证据。

### A2 公共图文边界修正

独立复核发现原 A2 第 548 行与已实现布局不符：`ImportedContent.kt`、`QuestionImageMarker.kt`、`QuestionImageBinder.kt` 曾放在 importer，AI/cloud 为消费公共类型而增加了解析模块依赖。本轮按原方案消除该偏差：三文件原字节移回 core，保留 `com.shiti.quiz.importer.assets` 包名，删除 AI/cloud 的两行 `api(importer)`，继续使用 `api(core)`。DocumentAssetDecoder 与真正文件解析仍在 importer，宿主实际需要的 importer 依赖不变，未新增兼容别名。

[核心契约测试](../../apps/android/shared/core/src/desktopTest/kotlin/com/shiti/quiz/core/ImportAssetBoundaryTest.kt)先在仅依赖 core 的源集编译失败，缺失恰为待回迁的四个公共类型；这是编译期结构 RED，不是两项已执行断言失败。[新增守卫对照](../../scripts/tests/changed-gates.Tests.ps1)包含一个 core-only 阳性和 AI/cloud 各两项工作树/暂存违规阴性，RED 为 1 过/4 失败，GREEN 为 5/5。首次通配选择没有选中用例，被“No fixture cases selected”拒绝，不计有效 RED；随后使用五个确切用例名。

检查点 `6b55e5b` → `4649617`。同一核心目标 GREEN 为 2/2；core/importer/AI/cloud 全量定向为 37+39+45+14=135/135，均零失败、错误和跳过；Android、Compose、桌面消费者编译及真实 SQLDelight 生成/迁移命令链通过；该次接口生成标记为 UP-TO-DATE，只证明命令成功和输出已最新，不称该次重新生成。证据包括[编译 RED](../../.reports/drafts/remaining-acceptance-20261129/a2-core-red.log)、[守卫 RED](../../.reports/drafts/remaining-acceptance-20261129/a2-boundaries-red-valid.log)、[消费者 GREEN](../../.reports/drafts/remaining-acceptance-20261129/a2-consumers-green.log)、[守卫 GREEN](../../.reports/drafts/remaining-acceptance-20261129/a2-boundaries-green.log)和[宿主/SQLDelight GREEN](../../.reports/drafts/remaining-acceptance-20261129/a2-hosts-green.log)。

[移动前后指纹](../../.reports/drafts/remaining-acceptance-20261129/a2-move-fingerprints.json)确认三个文件的 SHA-256 逐项相等；[独立 XML/JAR 核验](../../.reports/drafts/remaining-acceptance-20261129/a2-green-verification.json)确认四个原 FQN 均只出现于 core-desktop.jar，importer/AI/cloud JAR 没有副本。所有旧测试保留，最终九模块另起完整 Fresh，不沿用旧布局的 855 数字。架构图和公共规则归属已同步校准；维护手册的不存在任务名已改为实际 `generateCommonMainQuizDatabaseInterface` 并实跑。

### 最终完整矩阵与产物

最终受测 `46496173a4b557fd8d4a95312a2a647f972b4850`；新运行 `20261129-012835-594384`，Fresh/Offline/Packaging 均实际启用，退出码 0，16/16 门禁 Passed，耗时 620.61 秒。[原始状态](../../.reports/drafts/refactor-validation/20261129-012835-594384/status.json)与[独立核验](../../.reports/drafts/remaining-acceptance-20261129/fresh-verification-accepted.json)一致。

| 模块 | total | passed | failed | errors | skipped | 新 XML |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| shared/application | 5 | 5 | 0 | 0 | 0 | 1 |
| shared/importer | 39 | 39 | 0 | 0 | 0 | 7 |
| shared/core | 37 | 37 | 0 | 0 | 0 | 6 |
| shared/data | 107 | 107 | 0 | 0 | 0 | 18 |
| shared/ai | 45 | 45 | 0 | 0 | 0 | 1 |
| shared/cloud | 14 | 14 | 0 | 0 | 0 | 2 |
| composeApp | 178 | 178 | 0 | 0 | 0 | 40 |
| desktopApp | 7 | 7 | 0 | 0 | 0 | 3 |
| app | 425 | 424 | 0 | 0 | 1 | 71 |
| 合计 | 857 | 856 | 0 | 0 | 1 | 149 |

149 份 XML 均在本轮运行时段写入，suite 声明与实际 testcase 逐项对拍；reusedXml=0、reusedTestTasks=[]。独立重算全局计数与逐模块 passed，汇总核验器另经 1 个阳性及 7 个篡改阴性自证。唯一跳过是普通变体 `LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting`；不计为通过。解析器 73/73、SQLDelight 迁移、双变体 Lint/APK、Desktop JAR 与 EXE/MSI 均通过。设备 15 项、Python 27 项、F7 控制流 22 项和 Git/边界夹具 50 项各有独立证据链，不加进九模块的 857；JVM 运行器 4 项及核心新增 2 项已是九模块子集。

1109 项源码指纹与冻结值一致，18 份历史发布物逐字节指纹未变。下表为最后一次 Gradle 打包之后采集、经独立重新读取对拍并已[保全不可变副本](../../.reports/drafts/remaining-acceptance-20261129/final-artifact-preservation.json)的五类产物：

| 产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| [Debug APK](../../.reports/drafts/remaining-acceptance-20261129/artifacts-final/app-native-debug.apk) | 34027386 | `7de3d5fa54d3424c8cf20711f02acc16e5b829a221b5063a484a3ff13d671ad1` |
| [Release APK](../../.reports/drafts/remaining-acceptance-20261129/artifacts-final/app-native-release.apk) | 11209000 | `bfce2c3c056777d6f6935bf42dbb386dee79d3c99ddbd9c5e66cb48aa971a9e3` |
| [Desktop JAR](../../.reports/drafts/remaining-acceptance-20261129/artifacts-final/desktopApp.jar) | 63888 | `b7cccef57490a728aeed0db9f1a02a755f077da1a0c924d908a2867c81882210` |
| [Windows EXE](../../.reports/drafts/remaining-acceptance-20261129/artifacts-final/ShitiQuiz-0.9.22.exe) | 85126656 | `242c6940043d0bf5ddbd0bed5acd53db3a028f0c161ac513e67cdeeb1fca8c2d` |
| [Windows MSI](../../.reports/drafts/remaining-acceptance-20261129/artifacts-final/ShitiQuiz-0.9.22.msi) | 84442988 | `df413398b9e010b3cb95ac00f6e574e470eaf5ac63bdedf689e3949bb13d4c0d` |

全套 Git/依赖边界夹具为 50/50（[机器回执](../../.reports/drafts/remaining-acceptance-20261129/changed-gates-full-green.json)），包括新 core-only 阳性及四项 AI/cloud 工作树/暂存阴性。其余普通 F7 控制流 22/22 与设备 XML 守卫 27/27 分别保留原始日志，不以 stub 替代真实产物。

### Android 与 Windows 冒烟

最终 Android 辅助脚本首轮因坐标正则错误退出 1（已安装和捕获首页），次轮遇到 UiAutomator 空层级退出 1；两轮都正常关闭模拟器，均不记为产品通过。原脚本与[首轮失败记录](../../.reports/drafts/remaining-acceptance-20261129/android-final-first-attempt-failure.json)、[次轮失败记录](../../.reports/drafts/remaining-acceptance-20261129/android-final-second-attempt-failure.json)保留。修正坐标解析、增加有界层级等待及逐次原始 dump 留存后，以 final-stable 新名称完成五个真实落点；没有接受空 XML 或改写旧失败。

最终 Fresh Debug APK 的 SHA-256 为 `7de3d5fa54d3424c8cf20711f02acc16e5b829a221b5063a484a3ff13d671ad1`，与[最终导航回执](../../.reports/drafts/remaining-acceptance-20261129/android-ui-verification-final.json)及不可变产物副本一致。在本轮独立 API 36 AVD 安装、冷启动并实际点击“题库→复习→我的→刷题”，五个落点依次为首页、题库管理、错题本、设置与资料、返回首页；各页四组根导航、页面标记、XML/PNG 指纹均通过，模拟器退出 0。测试 AVD 唤醒并关闭系统动画以稳定自动化；此为无题库空状态导航，不等于非空练习、物理真机或在线服务 E2E。

最终 Windows app-image 在本轮 Fresh 之后通过普通增量 `createDistributable --offline` 生成；该命令不计作新的 Fresh 测试。[最终运行回执](../../.reports/drafts/remaining-acceptance-20261129/desktop-runtime-probe-final.json)记录 211 个整包文件、8 个项目 JAR 均与当前构建 SHA 相同，启动/退出前后整包指纹不变；新建隔离 LOCALAPPDATA 中数据库 schema=4、integrity_check=ok。窗口标题“拾题”、v0.9.22 首页已实际阅图（[最终截图](../../.reports/drafts/remaining-acceptance-20261129/desktop-packaged-home-final.png)）。窗口搜索覆盖 launcher 后代，截图使用实际 DPI 坐标，中心命中所属进程且外部对照不命中；foregroundOwned=false 原样保留，只证明首页可见，不声称取得键盘焦点或完成全套桌面交互。WM_CLOSE 后退出码 0、无强制终止，已观察进程及其后代的剩余列表为空。

首次桌面探针只找 launcher PID 导致假阴性；首次截图因遮挡/DPI 取区不正确而废弃，另有一次只因前台焦点标志 false 退出 1，旧回执均保留。此前 visible 烟测仅绑定 launcher；最终烟测增加[整包清单](../../.reports/drafts/remaining-acceptance-20261129/desktop-bundle-manifest-final.json)、8 项目 JAR 精确匹配及后代退出检查。launcher SHA `1cdc0815bf993eb03189025b2ef67ee343cea100ebed50bf56acfc363ee4f522` 与完整包绑定分别记录，未用相同 launcher 字节代替版本绑定。

## 仍需外部输入的边界

- P5：合法取得、question 非空的真实历史库一致性副本。当前只读预检 integrity_check=ok、user_version=1、三表计数均 0；原库 SHA-256 前后不变。未升级或写入原库，未把合成库当真实样本。
- 缺 P5 时，A3 的真实旧库内容验收和 D 的同一旧记录双端字段对照仍未完成。已有合成迁移测试及结构校验继续保留，但不代替真实内容证明。
- 最终 Android Release APK 的签名有效，证书 SHA-256 `77311ab12f330061b4b03a237cf3b1ff14703eb37542840953317d78dec80f68` 与既有发行 APK 基线相同；测试运行器仅存在测试 APK，未混入 Debug 产品 DEX，见[最终 Android 产物核验](../../.reports/drafts/remaining-acceptance-20261129/artifact-checks.json)。Windows 应用 EXE 与 EXE/MSI 安装器均为 NotSigned，见[最终签名回执](../../.reports/drafts/remaining-acceptance-20261129/windows-signatures-final.json)。当前未发布，不称可发行。
- 物理真机、hosted CI 和在线 AI/MinerU/WebDAV E2E 仍未验证；模拟器与本地结果不替代它们。Windows 安装/升级/卸载按原方案继续列为后续独立验收，未勾选完成。
- 覆盖率未新增测量；测试数量不等于 80% 覆盖率。普通变体原公式比较条件跳过仍需按专项结果另行记录。
