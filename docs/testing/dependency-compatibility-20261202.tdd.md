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

## 当前验证命令

- apps/android/gradlew.bat help：通过。
- :app:compileNativeDebugUnitTestKotlin :desktopApp:compileTestKotlin：通过。
- :app:testNativeDebugUnitTest --tests com.shiti.quiz.ui.text.MathRichTextTest：8项通过。
- Native及shared六模块和desktopApp回归XML已取得：890项中889通过、1既有跳过，零失败；完整Compose回归仍待处理。
- python -B -m unittest discover -s scripts/tests -p test_release_version.py -v：22项通过。

## 仍在验证的项目

新Skiko0.150.2在本机Compose DesktopUiFlowTest绘制时持续占用CPU，已保存线程转储并停止该轮测试，未将停滞视为通过。托管Linux/Windows完整CI、Lint/Release、两公式后端、模拟器、独立parser及Windows打包继续作为合入条件。最终结果随后更新。

## 保全和边界

应用版本仍0.9.26/code260，targetSdk34/minSdk26保持；主目录三份未提交UI完整diff/文件SHA、index/stash和v0.9.26-native tag已逐项核对。SQLDelight仍2.0.2，不改数据库wire及迁移合同。完整外部验收不由CI替代。

本地完整原始日志、XML摘要和版本门禁RED/GREEN证据在该隔离工作树的.reports/drafts/dependency-errors-20261202。
