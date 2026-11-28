# 分组练习跨题库替换修复补充验证记录（2026-11-28）

> 本文是对 [最新独立再验收修复证据](./reacceptance-fixes-20261128.tdd.md) 的后续补充。最新修复提交为 d30691f7816354afd32d9d3c3177b27a6d1af6c4；本地 Fresh 全部 15 个门禁通过，851 项测试中 850 通过、1 项既有条件跳过，零失败/错误。本地提交后仍未推送或发布。

## 发现与修复

独立代码审阅指出：分组练习的当前题目来源可不同于 activeBankId；整库替换若只按活动题库判断，会跳过练习结算，并在替换成功后保留旧题目快照。

[实现](../../apps/android/app/src/native/java/com/shiti/quiz/state/QuizCatalogController.kt#L331-L388) 在题库内容变更前遍历当前练习快照，通过每道题的来源映射判断目标题库是否被会话使用。受影响时先执行真实练习结算；结算失败立即拒绝替换，成功后清理旧练习状态。原活动题库对应的考试重置行为保持不变。

[新增回归](../../apps/android/app/src/testNative/java/com/shiti/quiz/state/PracticeDestructiveTransitionTest.kt#L74-L123) 覆盖两种路径：

- 分组练习当前显示另一题库的题目，但整个会话仍包含待替换的非活动来源库；真实 COMMIT 失败后，替换被拒且题库、练习会话和已答记录保持。
- 提交成功后替换非活动来源库，旧练习快照被清除，已提交记录仍保留。

修复前两条新回归均为有效 RED，失败分别落在“提交失败却仍替换”和“成功替换后未清除快照”的业务断言；原始结果保存在 [RED 结果](../../.reports/drafts/reacceptance-fixes-20261128/red-group-bank-replacement-v2/result.json)。最终针对四类相关 Android 测试的定向运行 **29/29 通过**，零失败/错误/跳过，见 [定向 GREEN 结果](../../.reports/drafts/reacceptance-fixes-20261128/green-android-group-replacement-final2/result.json)。

## 完整 Fresh 离线验证

运行于 d30691f，比较基线 main@55ab7ba9ee291040c826cbcff3129cbb612d47fd，JDK 21、Gradle 8.7、离线、Fresh 模式；命令为：

```powershell
pwsh -NoLogo -NoProfile -File V:\scripts\run-local-gates.ps1 -SourceRoot V:\ -BaseRef 55ab7ba9ee291040c826cbcff3129cbb612d47fd -Fresh -Offline
```


- **15/15 门禁通过**；Fresh 总耗时 518.43 秒。
- 测试总计 **851 项**：850 通过、0 失败、0 错误、1 项既有条件跳过；测试任务无复用、XML 均为本轮新生成。
- 解析器回归 73/73；迁移验证、双变体 Android Lint、Debug/Release APK 构建与 Desktop JAR 构建通过。
- 打包参数未请求；本次不证明 EXE/MSI 安装、签名或发布验收。
- [完整门禁状态](../../.reports/drafts/refactor-validation/20261128-225228-a86468/status.json) · [测试统计](../../.reports/drafts/refactor-validation/20261128-225228-a86468/tests.txt)。

## 仍未验的边界

- P5 仍缺脱敏且 question 表非空的真实历史库副本；真实内容迁移和双端字段对照未完成。
- 物理设备、hosted CI、Windows 安装/升级/卸载、发行签名与在线 AI/MinerU/WebDAV 验收仍未完成。
- 本轮未读取任何用户真实数据库；未推送或发布。Fresh 本地通过不替代以上验收。
