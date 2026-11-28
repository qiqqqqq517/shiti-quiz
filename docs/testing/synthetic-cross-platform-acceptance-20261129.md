# 合成题库跨端补充验收 · 2026-11-29

## 结论与边界

本轮补充的 **Android 最终 APK 实际交互 → 完整备份 → Windows 最终打包 JAR 数据层 → 新 JVM 重开** 链路通过。样本仅为 1 个合成题库、2 道单选题；实际交卷产生 1 条答卷、1 条错题，答对 1 题，得分 50/100。未发现本轮链路需要修改的生产实现。

**正式全量验收仍未闭环。** Windows 非空 GUI 工作流受当前非交互会话阻断；本轮 Windows 结果属于生产打包 JAR 的 API 集成验证。合成数据不具备 P5 真实历史内容资格，也不覆盖真机、hosted CI、在线服务及 Windows 安装链路。

本轮没有执行 Gradle、重建产品、修改生产源码、合入 main、推送或发布。此前受测提交仍为 `46496173a4b557fd8d4a95312a2a647f972b4850`，完整 Fresh 仍为 16/16、857 总数中 856 通过 / 1 条件跳过、0 失败或错误。新增工作流与核验器自证不加入该计数。基线见[最终重构验收报告](<remaining-refactor-acceptance-20261129.tdd.md>)。

## 受测载体与隔离

- Android：最终 Native Debug APK，SHA-256 为 `7de3d5fa54d3424c8cf20711f02acc16e5b829a221b5063a484a3ff13d671ad1`。使用专属 `ShitiNonemptyAcceptance36` / `emulator-5582`，安装前确认没有本应用数据。
- Windows：仅加载最终 app-image 的 `ShitiQuiz/app/*.jar`，使用固定 JDK `21.0.13.1+2`。实际 `BackupCodec` 与 `DesktopDatabaseDriverFactory` 的 CodeSource 均指向打包的 `data-desktop-97d49030998625de6872d7fd8fb63ad.jar`；未从 Gradle 缓存或源码重编生产类。
- 两次 Windows 恢复分别使用证据目录内新建的数据根；后续重开同一回导数据根，不再提供恢复输入。未打开真实用户库进行 SQL 查询，只复核既有保护文件的 SHA-256。
- [合成种子](<../../.reports/drafts/nonempty-acceptance-20261129/synthetic-seed.json>) 明确标记 synthetic-only / not-P5；无图片、墨迹、收藏、斩题或真实用户内容。

## 实际操作及结果

| 阶段 | 操作 | 已核实结果 |
|---|---|---|
| Windows 种子 | 生产 `BackupCodec.restore/exportZip` | 1 个题库、2 题、0 答卷；完整 ZIP 只有 `backup.json` |
| Android 导入 | 我的 → 数据管理 → 导入题库 → 系统文件选择器 | 提示“已导入 1 个题库”；题库列表 1 库 / 2 题；未启用同时恢复偏好 |
| Android 考试 | 题库详情 → 进入考试 → 全部 2 题 → 开始考试 | 随机顺序为题二、题一；均选 B，分别正确、错误；实际交卷结果 50/100 |
| Android 重开 | 导出基线 → force-stop → 确认旧进程消失 → 新进程启动 | PID 4498 → 6259；学习记录列表仍为 1 条；同一答卷及错误题快照可打开；错题本仍为 1 条未掌握 |
| Android 再导出 | 数据管理 → 导出全部 → 系统保存对话框 | 两份备份逐字段对拍，只有 `exportedAt` 改变，其他原始 JSON 结构完全相同 |
| Windows 回导 | 生产 API 恢复 Android 完整 ZIP | 1 库 / 2 题 / 1 答卷 / 1 错题；原答卷 ID、题目顺序、答案、分数、时间和来源关联保持一致 |
| Windows 再开 | 新 JVM 打开已存在的同一 SQLite 文件，仅导出 | 所有内容与回导结果语义一致；两份隔离 Windows 库均 schema 4、integrity_check=ok |

保留的答卷 ID 为 `exam_6748b8e1-5524-4c0c-9a3c-2d22df73acca`。Android 副本导入按合同把原 bank ID 改为 `bank_1795890142539_0`；question IDs 不变，答卷和逐题来源引用均绑定新 bank ID。回导 Windows 后这些 ID 全部保持。

[交卷结果截图](<../../.reports/drafts/nonempty-acceptance-20261129/android-exam-result-1795890246620718300-0.png>) 与[重开后错误题详情截图](<../../.reports/drafts/nonempty-acceptance-20261129/android-record-wrong-restarted-1795890383810170000-0.png>) 均保留，另有原始 UIAutomator XML。截图支持功能状态核对，不代表全面响应式排版验收。

## 字段比较口径

[严格核验器](<../../.reports/drafts/nonempty-acceptance-20261129/verify_roundtrip.py>) 对比完整内容，保留数组顺序及本样本出现的全部字段；跨端只忽略根级 `exportedBy/exportedAt`，种子导入另应用已声明的 bank ID 映射。Android 强停前后采用更严格的原始结构比较，仅忽略 `exportedAt`。

跨端缺省编码差异仅补齐：题目的空 `blankAnswers/clozeItems/subQuestions/inkStrokes/warnings`、默认 `reviewStatus="approved"`，以及逐题结果的空 `userBlankAnswers`。已有非空值不删除、不改写。依据为 [Native 编解码](<../../apps/android/app/src/native/java/com/shiti/quiz/state/QuizContentCodec.kt#L530-L549>)、[Native 默认值省略](<../../apps/android/app/src/native/java/com/shiti/quiz/state/QuizContentCodec.kt#L767-L777>) 和[共享答卷编解码](<../../apps/android/shared/data/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/data/StudyStateCodec.kt#L67-L104>)。

8 项阴性对照分别篡改答卷 ID、作答、错题计数、审核状态、warnings、题目顺序、删除答卷及来源 bank ID，均被判定为不等。它们是核验器自证，不是新增产品测试。种子关键字段另经独立只读审计确认。

## 证据与复算

- [往返核验 JSON](<../../.reports/drafts/nonempty-acceptance-20261129/roundtrip-verification.json>)：结果、ID 映射、8 项对照、UI 与文件指纹。
- [Android 强停前 ZIP](<../../.reports/drafts/nonempty-acceptance-20261129/android-before-restart.zip>)、[强停后 ZIP](<../../.reports/drafts/nonempty-acceptance-20261129/android-after-restart.zip>)、[Windows 回导后的 JSON](<../../.reports/drafts/nonempty-acceptance-20261129/windows-roundtrip-store/canonical.json>)、[新 JVM 重开的 JSON](<../../.reports/drafts/nonempty-acceptance-20261129/windows-roundtrip-store/canonical-reopened.json>)。
- [完整原始差异](<../../.reports/drafts/nonempty-acceptance-20261129/raw-field-differences.json>)：保留未归一前的全部结构差异，不以 ZIP 字节相等作为跨端判据。
- [Windows 恢复进程](<../../.reports/drafts/nonempty-acceptance-20261129/windows-roundtrip-store-process.json>) 与[重开进程](<../../.reports/drafts/nonempty-acceptance-20261129/windows-reopen-processes.json>)：真实 argv、退出码、标准输出和标准错误。
- [原证据保全复查](<../../.reports/drafts/nonempty-acceptance-20261129/post-flow-preservation.json>)：1109 源文件、18 历史发布物、5 个最终产物、211 个 app-image 文件、8 个项目 JAR 及原用户库 SHA 均保持。

在保留本机证据目录的前提下，可从项目根复算：

```powershell
python .reports/drafts/nonempty-acceptance-20261129/verify_roundtrip.py
python .reports/drafts/nonempty-acceptance-20261129/recheck_preservation.py
```

这些是本机证据复核命令，依赖被保留的 ZIP、数据库、UI 截图和既有最终矩阵；不声称仅凭 Git 克隆就能重现本次运行。原始证据位于忽略的本地报告目录。

## 独立只读复核

独立审查者未运行原核验脚本，而是从 ZIP/JSON 单独复算：重启与 Windows 重开均只有导出时间改变；Android→Windows 的 29 处原始差异中，2 处为导出元数据，27 处为有源码依据的显式默认值。另复核 14/14 已登记文件指纹、7/7 UI 与截图证据、211/211 整包文件以及 8/8 篡改对照，限定本批合成样本判 PASS。详见[独立回执](<../../.reports/drafts/nonempty-acceptance-20261129/independent-review.json>)。全字段比较不代表任意未来 schema 兼容性已验证。

## 阻断、失败尝试与未验项

[当前桌面环境证据](<../../.reports/drafts/nonempty-acceptance-20261129/windows-input-desktop.json>) 再次记录 `OpenInputDesktop=false`、error 5、foreground HWND 0；UIA 仅有 AWT frame/canvas。Windows 非空 GUI 导入、答题和恢复没有通过，仍需可交互的 Windows 会话后补测。

[探针尝试记录](<../../.reports/drafts/nonempty-acceptance-20261129/probe-attempts.json>) 保留两个无效启动：app-image 未附带 java.exe；PowerShell 拆分未加引号的 JVM 属性。前者 shell 误沿用 javac 的退出码 0，但 JVM 主类未执行，未计作成功；后者 ClassNotFoundException 非零退出。有效结果仅采用固定 JDK、显式 argv 与实际 API 输出，两个无效启动不作业务 RED。

P5 仍需要合法、脱敏、question 非空的真实历史库一致性副本；合成样本不替代迁移验收。本轮还未覆盖图片/墨迹、非默认 AI 元数据、收藏/斩题、物理设备、hosted CI、在线 AI/MinerU/WebDAV、Windows 安装升级卸载或签名。Windows 安装器仍未签名。专属模拟器已正常退出，未清除其证据数据。
