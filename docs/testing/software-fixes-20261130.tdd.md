# 0.9.24 缺陷修复 TDD 证据（2026-11-30）

受测提交：`5f7e5d2e5b27fec4d0f040e68d7c2ed55af83fa2`（分支 `fix/ci-acceptance-20261130`，基线 `22661b33613db0ee40eed24ff078969ff084107d`）。

本文件记录本轮每项修复的有效 RED → GREEN 与最终门禁，作为发布附件的可追溯索引。原始回执、XML 与逐文件指纹保留在本地 `.reports/drafts/`（该目录不入库）。

## 完整门禁

- 方式：`scripts/run-local-gates.ps1 -Fresh -Offline -Packaging`，JDK 21，ASCII 映射路径 `Y:\apps\android`。
- 结果：16/16 门禁 Passed；测试 1021 项，1020 通过、1 跳过、0 失败、0 错误；176 份 XML 全部本次重新生成（复用 0）；解析器回归 73/73。
- 唯一跳过：`LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting`，由既有 `LATEX_COMPARISON_ENABLED` 条件关闭。
- 源码冻结：运行前后 `apps/android/` 与 `scripts/` 下 501 份源文件逐文件字节数与 SHA-256 一致，`sourceChangedDuringRun` 为空。

## RED → GREEN 对照

| 缺陷 | RED | GREEN |
| --- | --- | --- |
| CSV EOF 未闭合引号被当作正常记录 | `parser-red` 2 项预期失败 | `parser-green` 2/2 |
| 合法 U+FFFD 被误判为 UTF-8 损坏 | 同上批次 | 同上批次 2/2 |
| 练习保存失败仍推进游标 | `native-red` | `native-green` |
| WebDAV 设置写入非原子 | `native-red` | `native-green` |
| 导入/导出确认后状态不一致 | `native-red` | `native-green` |
| MinerU 响应 URL 守卫与错误体透出 | `network-red-v2`、`cloud-red-v3`、`mineru-state-red` | `network-green` |
| AI 结构化异常保留上游正文 | `ai-red-v3` 1 项预期失败 | 同目标 1/1 |
| 桌面真实 COMMIT 失败后不可重试 | `compose-red`（真实驱动） | `compose-green` 1/1 |
| AI 阅读子题答案接受宽松 JSON | `ai-reading-strict-red-v2` 3 项中 1 项预期失败 | `ai-reading-strict-green-v1` 3/3 |
| 识别宿主原始异常写入界面与设置 | `recognition-error-policy-red-v1` 2/2 失败 | `recognition-error-policy-green-v2` 2/2 |
| 导出跨配置变更丢失结果 / 失败清理丢终态 | `backup-failed-picker-recreation-red-v1` 1/1 失败 | `backup-export-lifecycle-green-v8` 13/13 |
| ZIP 目录条目绕过 10 MiB / 50 MiB / 500 条上限 | `zip-directory-red-v1` 2 项预期失败 | `zip-directory-green-v2` 2/2 |
| 导出快照未冻结、编码期间清库删图 | `backup-export-concurrency-red-v3` | `backup-export-snapshot-green-v3` 24/24 |
| WebDAV 快照图片租约未释放 | 见下方说明 | `webdav-lease-green-v6` 9/9 |

## 需要如实说明的两点

1. **WebDAV 租约泄漏**由独立只读复核按调用链确认（取快照后直接编码，无 `finally` 释放）。修复与测试夹具接线同批落地，因此没有保留"修复前失败、修复后通过"的独立测试记录；修复后回归实际执行的是带图片租约的快照分支。
2. 过程中多次出现"运行了 0 个测试"的回执，均为编译失败（如 `Unresolved reference`、内部类型暴露），已原样保留，未计入有效 RED。

## 未覆盖范围

真实非空历史数据库迁移、物理设备完整往返、Windows 安装/升级/卸载与持续前台 GUI、托管 CI、线上 AI/MinerU/WebDAV 服务、Windows Authenticode 签名均未在本轮验证。`fullAcceptancePassed=false`。
