# 依赖升级兼容性修复验证

本任务来自依赖PR15、17、18、19的真实构建及测试失败。起点main0404a7fe345d2295626eac4056155edca730f2f7；四项更新在隔离分支整合为71597a511eb9198d3c6076f2d4d943ef839b181b后复现构建失败。

## 修复与证据

| 行为 | RED | 修复与当前GREEN范围 |
|---|---|---|
| 配套Kotlin/Compose/Gradle/AGP配置 | 整合树运行help因buildLogic旧kotlinOptions DSL失败 | compilerOptions、Compose compiler插件、AGP9.5.3/SDK37及旧KMP官方过渡项；同一help通过 |
| 共享图标依赖 | 双端编译产生129条Icons未解析错误 | 显式声明原KMP material-icons-extended1.7.3，未改原图标或UI |
| 新Kotlin/OkHttp测试API | 原生单测编译出现异构array交叉类型与Call新增接口错误 | 显式Any/Any?保持原值；FakeCall保留原同步行为并委托非执行接口，双端生产及测试编译通过 |
| 备份回归临时目录 | 完整回归编译因createTempDir被新Kotlin禁止 | 八处改Files.createTempDirectory，原测试体和finally清理保留；shared:data108项无失败 |
| 非版本构建配置不触发发版升级比较 | 22测试方法在新增CLI flag未实现时出现20个失败断言/子项；9个旧方法均ok | 新增--changed-since；22个真实CLI/合同回归全部通过，默认打包严格比较逻辑保留 |
| Robolectric API34公式测试 | 原PR17原始XML8项缺VirtualDeviceListener失败 | 整组迁移后未改测试SDK/断言，原8项8通过0跳；完整原生513项512通过1既有跳过 |
| 独立解析器公共源 | 首轮 Hosted runner 报 expect/actual 同模块错误 | compileKotlin 惰性标记 commonMain；真实 runner 及 comparator 均 73/73，原生产解析器和样例不改 |
| Windows 凭据保护冷启动 | Hosted 原始 XML 在 save 的 DPAPI 操作 15.905 秒超时 | 有界期限 15→60 秒，清理与原子替换规则保留；本地四项真实当前用户 DPAPI 测试通过 |
| 本地编译 SDK 检查 | 仅含 API37.0 的成功夹具被旧 API34 检查误拒 | 同时支持正常 37 与 37.0 平台目录，API34-only 在 Gradle 前拒绝；正反两项定向 GREEN |
| 打包契约发布基线 | 三项原有 WiX 条件测试因未传 ReleasedRef 提前失败 | 使用真实旧版本 tag 和更高候选版本，strict guard 不改，原三项断言 GREEN |

## 当前验证命令

- apps/android/gradlew.bat help：通过。
- :app:compileNativeDebugUnitTestKotlin :desktopApp:compileTestKotlin：通过。
- :app:testNativeDebugUnitTest --tests com.shiti.quiz.ui.text.MathRichTextTest：8项通过。
- 最终九模块完整回归及数据库迁移任务：BUILD SUCCESSFUL，181 份真实 XML 共 1115 项，1114 通过、1 既有跳过、0 失败/错误；其中 Compose 225/225、desktopApp 7/7。
- python -B -m unittest discover -s scripts/tests -p test_release_version.py -v：22项通过。
- 固定 JDK21 和实际 WiX 环境运行 scripts/tests/test_*.py：72/72 通过，0 条件跳过，包含三个打包契约及 SDK37/37.0/API34-only 正反验证。
- 独立 parser runner + Python comparator：两者均 cases=73 passed=73 failed=0。
- Windows createDistributable/packageExe/packageMsi Fresh：40/40 任务真实执行，EXE/MSI 成功；Android Debug/Lint/Release 本地构建成功。

## 运行时适配与平台验证

Compose 1.12.2 的 ScrollBy 改为动画执行，冻结时钟的测试在 performScrollTo 内部无限重试；线程采样中的 RenderNode 绘制栈并非已证实根因。滚动操作临时开启时钟、finally 恢复原策略后，原卡住用例已通过；渲染回退和调度器试验均已撤回。输入后等待受控字段发布、保存前滚动组成实际按钮后，原输入/保存断言通过。两个 Escape 失败进一步定位为离屏宿主缺少原生窗口的返回键输入桥；测试在同一官方 NavigationEvent dispatcher 注册输入，先让真实 scene 处理 Down/Up，仅未消费的 Escape Down 转为 nonpredictive back completion，finally 解绑。八项键盘用例已通过，包含不可关闭、内容消费及一次回调三个真实 Dialog 正反边界；原学习页和数据库断言保留。NavigationEvent 1.1.1 仅显式加入 desktopTest 编译依赖，与已有运行时解析版本一致。

独立 parser 已用 -Xcommon-sources 标明公共源，同版 Kotlin 真实编译及原 73 样例、Python comparator 均为 73/73。Windows 当前用户 DPAPI 四项测试通过；超时上限由 15 秒调整为 60 秒，原失败保护保持。首轮 Hosted 的 Android/Lint/Release、两公式后端及 API34 模拟器均已成功，Linux parser 与 Windows 冷启动失败由后续提交复验。

本地 Windows jlink 的 UTF-8 参数文件被原生启动器按系统代码页解释，运行时曾落入误编码路径。同一工作树改用临时 ASCII V 盘映射，并以 --rerun-tasks --no-build-cache 刷新旧绝对路径任务状态后，createDistributable/packageExe/packageMsi 全部成功，40 项任务均真实执行；映射完成后已核验移除。该本地处置未改变生产配置。未配置发布签名时 Android Release APK 为 unsigned，本任务不创建或替换发行资产。

## 保全和边界

应用版本仍0.9.26/code260，targetSdk34/minSdk26保持；主目录三份未提交UI完整diff/文件SHA、index/stash和v0.9.26-native tag已逐项核对。SQLDelight仍2.0.2，不改数据库wire及迁移合同。完整外部验收不由CI替代，fullAcceptancePassed=false。未在本任务补做真实非空旧库、物理设备完整往返、安装生命周期、可信签名及在线服务验收；未提供正式覆盖率结论。AGP 9 的旧 DSL/Kotlin 过渡项仍有弃用警告，工具链高于 KGP 2.4.21 官方完全支持范围的组合仅按本报告实测矩阵认定。

本地完整原始日志、XML摘要和版本门禁RED/GREEN证据在该隔离工作树的.reports/drafts/dependency-errors-20261202。
