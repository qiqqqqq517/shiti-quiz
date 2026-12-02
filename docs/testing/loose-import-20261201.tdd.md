# 宽松题目格式与导入流程优化 · 验证记录

用户目标：优化题目导入，减少复制粘贴时对排版和答案写法的要求。范围为 Android 与 Windows 共用解析器、双文件选择与桌面核对；不改备份 wire、持久化协议、CSV/JSON 损坏输入拒绝规则，不调用外部 AI。

## 验收行为

1. Markdown 题目标题、列表选项、加粗字段可进入核对；保留正文强调、公式、图片标记和代码围栏内容。
2. `(12)` / `（12）` / `Question 12:` / `Q12.` 保留显式原题号，双文件按原题号匹配。主观题分项与括号数学表达式不能变成新题。
3. 独立答案文件和桌面核对支持多选常见分隔写法；题号范围、排序/逐槽答案的顺序与重复、主观答案标点保持。
4. Android 双文件允许分别选择、重选题目与答案，取消选择保留草稿。
5. Windows 编辑后可直接保存，并在保存前执行校验；保留显式重新校验入口与持久化失败处理。

## 测试与证据

测试先于对应生产改动。初始共享格式测试在真实 Kotlin 独立 runner 执行 7 项，4 项因目标能力缺失而失败；分隔多选答案的后续 8 项中 5 项有效失败。括号数学负例暴露新兼容路径误拆，补守卫后重验。首次 GREEN 的两项失败只是测试期望未遵循既有全角问号归一，已按 UTF-8 XML 原文校正；不算产品缺陷。

运行器入口：`test/native-parser-regression/runner`，通过本地临时 init 脚本加入共享 importer 的现有 JUnit 测试；直接编译当前生产 Kotlin 源码。原始 XML、命令回执与源码指纹保存在 `.reports/drafts/loose-import-20261201/`。

## 构建环境边界

当前基线 `8fee1ef7a1b9e4ca1d6f8dbd8dac677272858581` 相对已发布构建 `44f0dc4` 的代码差异只有两份 CI 配置及版本目录。默认离线构建在 AGP `9.5.3` 插件解析阶段失败，未执行测试。

为验证本轮源码，建立隔离验证 checkout，逐字复制本轮变更并记录 SHA-256；仅该 checkout 的版本目录使用已发布 v0.9.25 的 AGP 8.5.2 / SQLDelight 2.0.2 / PDFBox 3.0.7 / WorkManager 2.9.1。主工作树的版本目录保持未改。隔离构建结果不能表述为当前主分支声明依赖下已通过。

全量共享 importer 90 项已通过（独立 JVM runner；其中本轮新增 19 项）。旧 CET 翻译学习资料测试曾拦下 Markdown 标题层级被清理的回归；已改为保留章节标题层级，只清理明确题号前标题，原测试恢复通过。嵌套强调和括号数学负例也均通过。

双端 UI 初始有效 RED：桌面 9 项执行、4 项失败；Android 3 项执行、3 项失败。均已归档原始 XML，失败对应新验收目标。

独立复核发现并纳入回归：括号隐式乘法/乘方与题干分点、装饰长文本的空白回溯、Java `Answer:` 控制流标签、C++ / C# / 成员调用被误当额外答案，以及判断题逐键输入。外部固定样例 63（`1-5: A B C`）曾拦下单题分隔答案规则误用于范围尾号的回归；已将扩展限制为显式答案标签规则，未修改样例预期。

首轮全模块运行中，新增导入回归均通过；一项原有桌面重启续练测试因合并语义树找不到“上次进度 · 第 2 题”失败，XML 同时证明未合并语义树中恰有一个同名节点。仅将该测试的定位和显示断言改为 `useUnmergedTree = true`，保留后续实际进入第二题的断言；生产续练逻辑未改。原始失败 XML 已独立归档，复跑整个桌面套件。

## 最终结果

| 验证项 | 实测结果 |
| --- | --- |
| 共享 importer 完整测试 | 98 / 98 通过 |
| Compose Desktop 完整测试 | 213 / 213 通过；修正旧语义查询后复跑整套 |
| Android Native 完整单元与 Robolectric 测试 | 513 项：512 通过、1 项既有条件跳过、0 失败 |
| 固定外部解析样例与 Python 逐题深比 | 73 / 73 通过，原预期未放宽 |
| Android Native Debug APK / Desktop JAR | 构建通过，字节数和 SHA-256 已归档 |
| Android Native Debug Lint | 通过，0 Error / Fatal |
| 变更源文件与隔离受测副本 | 13 / 13 文件 SHA-256 一致 |

合计 824 项模块测试：823 通过、1 项既有条件跳过、0 失败/错误（固定外部 73 样例单列）。以上均基于已发布 v0.9.25 四项依赖的隔离验证环境；默认 main 声明依赖仍在 AGP 9.5.3 解析前置阶段受阻，未宣称默认构建通过。

实际主构建命令（隔离 checkout 的 `apps/android`，JDK 21）：

```powershell
.\gradlew.bat :shared:importer:desktopTest :composeApp:desktopTest :app:testNativeDebugUnitTest :app:assembleNativeDebug :desktopApp:jar :app:lintNativeDebug --continue --offline --no-build-cache --console=plain
.\gradlew.bat :composeApp:desktopTest --offline --no-build-cache --console=plain
```

第二条为语义查询修正后的整个桌面套件复跑；其余模块源/测试未变，保留首轮成功 XML。证据索引：`.reports/drafts/loose-import-20261201/final-validation.json`、`green-final-test-summary.json`、`final-source.json`、`final-snapshot-check.json`，原失败轮亦保留。两次独立定向复核的已确认新增问题均已修复，最终不保留阻断项。

未提交、推送、发布或操作物理设备/真实用户数据库。未测量覆盖率，不宣称达到百分比门槛；物理设备、真实用户数据库及线上服务不在本轮验证范围，`fullAcceptancePassed=false`。

## 2026-12-02 复核回归补充

独立复核在待发布差异中发现两个遗漏类别：括号题号后接完整客观选项但无问句提示词、以及中文简答题的英文 Answer/Explanation 与无选项的 `Question N: Briefly describe...`。新增三个解析回归后，当前实现首轮实际 RED：3 项失败，分别命中括号题号被丢、英文短答答案/解析未提取、无选项英文简答整题未识别。另增答案区标题后紧邻括号题号回归，补足答案区恢复场景。

修复后当前源码定向 GREEN：共享 importer 桌面完整测试 131/131；Compose 定向 20/20（答案编辑 15、保存状态 4、保存前同步重验 1）。其中新增的4个回归全部通过。此前 `.reports/drafts/refactor-validation/20261202-034934-c1c333` 的 18/18 Fresh 和 1,108 项测试在上述复核修复之前，属于旧源码证据，不代表最终候选；最终发布 Fresh、样例、产物身份与摘要以本版本 Release 随附 `VALIDATION.md` 为准。

已保留组合题分点、案号、括号数学表达式、代码答案字段以及 U+2028 性能测试。物理设备、真实非空用户库迁移、Windows 安装生命周期、Hosted CI/覆盖率、在线服务与 Windows Authenticode 仍为独立未验证项；`fullAcceptancePassed=false`。
