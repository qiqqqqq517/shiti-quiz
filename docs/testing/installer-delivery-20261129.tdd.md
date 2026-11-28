# 双端安装交付修复与验收（2026-11-29）

## 当前证据

本轮依据用户持续完成两个安装包的要求，在 cf9d330 的已验产品实现上补充隔离安装与升级验收。Android APK 与 Windows EXE 为交付目标；MSI 是同载荷的独立安装验证入口。原用户数据库仅取 SHA-256 保全，未读写业务内容；历史发布物不覆盖。

## 同版升级的有效 RED

用户行为：已安装历史 0.9.22 的 Windows 用户，应能通过新安装包取得本次重构修复。

1. 从历史 EXE 的 RT_RCDATA/MSI 读取既有 MSI，在新建专属目录执行 `msiexec.exe /i historical-0.9.22.msi /qn /norestart /l*v <log> INSTALLDIR=<isolated>`，退出 0；HKLM 注册目录正确，安装 202 个文件。开始时该产品未安装。
2. 对重构版 `ShitiQuiz-0.9.22.msi` 执行同一安装命令，退出 **1638**（另一个版本已安装），202 个安装文件逐字节保持旧值，原用户库 SHA 未变。新旧包 ProductCode 同为 `{DBC02CC3-A27F-3859-BF04-5E0348587DAE}`，两个 Upgrade 区间均不包含等于 0.9.22；新修复无法覆盖旧版。
3. 此为实际安装行为 RED，独立于源码版本正则。原始回执、完整文件哈希和 UTF-16 MSI 日志位于[隔离证据目录](../../.reports/drafts/delivery-acceptance-20261129/)，包括 [旧版成功安装](../../.reports/drafts/delivery-acceptance-20261129/install-legacy-msi-result.json) 和 [同版失败](../../.reports/drafts/delivery-acceptance-20261129/install-current-msi-result.json)。

此前 EXE 在默认 TEMP 下无法创建临时文件；在独立 TEMP 下直接 Msi API 返回 1601，而独立 MSI 经系统 msiexec 成功。这两类环境/启动器尝试均保留，不能将 1601 计作同版升级 RED，EXE 入口仍须继续实测。

## 待执行

- 将 Android/Windows 推进至 0.9.23，Android versionCode 递增至 230，锁定既有 Windows UpgradeCode。
- 重建后复跑同一旧版升级，逐文件对照最终 app-image，检查实际安装版本与数据保留；再补卸载和重新安装。
- 普通 ZIP 导入的截断/缺失资产候选先做有效回归 RED，再决定修复。
- 最终重新运行完整 Fresh/Offline/Packaging；新产物不复用旧 0.9.22 的通过声明或指纹。

P5 真实非空历史库、物理真机、Windows 输入桌面、真实线上服务、hosted CI 与 Windows 可信签名等缺口继续独立列明，不由本轮隔离合成样本替代。覆盖率尚未测量。
