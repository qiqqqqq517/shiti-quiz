<div align="center">

<img src="assets/promo4.jpg" width="800" alt="拾题">
</div>

<br>

# 拾题

拾题 是一个轻量、开源的刷题工具，支持自导入题库、练习、考试与多端使用。

> 你手里有 Word、Excel、TXT、JSON，或者题目和答案分开的文件。拾题 尝试把这些内容自动识别成可练习、可考试、可复盘的个人题库。

后续构建目标为 Android 手机端与 Windows 桌面端。两端同步维护：Android 提供原生 APK，Windows 桌面版自 `v0.9.19` 起随 Release 提供 EXE 安装包与便携版发行包。

旧 Web 版与 Android WebView 仅作为历史资料和旧数据格式参考，不再纳入后续构建目标。

<img src="assets/shiti_quiz_ui_assets_v2_cutout/illus_me_settings.webp" width="150" align="right" alt="看板娘" />

> [!IMPORTANT]
> **更新节奏**：最近工作稍微闲了一些，应该会开始恢复更新。问题反馈仍欢迎提交。

<br clear="right">

---

## 快速开始

| 你的情况 | 下载什么 | 入口 |
| --- | --- | --- |
| Android 手机 | 标准版 APK（含 KaTeX 公式渲染）；纯文本可用 `-PnoRatex` 构建 Lite 版 | [下载](https://github.com/qiqqqqq517/shiti-quiz/releases/latest) |
| Windows 电脑 | Compose Desktop 安装版（EXE 向导安装）或便携版（解压后运行 `ShitiQuiz.exe`，无需安装） | [下载](https://github.com/qiqqqqq517/shiti-quiz/releases/latest) |

> Android APK 与 Windows 桌面发行包都从 [Releases/latest](https://github.com/qiqqqqq517/shiti-quiz/releases/latest) 获取。Windows 安装版按向导安装；便携版解压到任意目录后运行 `ShitiQuiz.exe`。两者数据都保存在当前 Windows 用户的 `%LOCALAPPDATA%\ShitiQuiz`。

> **当前仍处于测试阶段**，不建议用于高风险正式考试场景。**重要题库请定期备份。**

---

## 历史 Web 项目说明

早期版本曾提供浏览器客户端，代码保留在 `apps/web/` 和 Android 历史资源目录中，供查看旧实现、处理历史问题和评估数据迁移时参考。后续目标只构建 Android 手机端与 Windows Compose Desktop；不会继续构建 Web 客户端或 WebView 壳。旧 JSON/ZIP 数据兼容按迁移范围单独验证。

---

## 当前能力

以下功能描述 Android 原生版与 Windows Compose Desktop 版。两端复用共享解析、数据与备份能力，部分界面仍各自实现；后续按[共享 UI 七批收敛路线](docs/superpowers/plans/2026-11-29-shared-ui-convergence.md)逐步复用内容组件。系统能力也存在差异（Android 的后台自动备份与文档识别走系统服务，Windows 在应用运行期间调度）。详细边界见 [Android + Windows 工程说明](apps/android/README.md)。

### 刷题与考试

- **题型**：单选、多选、判断、填空（含多空）、简答题。
- **练习**：随机练习、顺序练习、考试、错题复习、收藏与学习记录。
- **范围与进度**：支持题库分组、跨题库练习范围和顺序练习进度。
- **原生特色**：即时/批量练习、随机练习优先未做题、背题、斩题、选项打乱、字号调整和智能复习。
- **公式排版**：KaTeX 离线渲染题干、选项、答案与解析中的 LaTeX；资源缺失或渲染失败时回退纯文本。
- **考试**：支持倒计时、答题卡、交卷提醒和结果统计。
- **快速编辑**：练习中可直接修改题目并写回来源题库。
- **学习记录**：每轮练习或考试生成独立记录，支持逐题复盘与只看错题筛选。

### 题库导入

- **格式**：支持 `docx`、`xlsx` / `csv`、`txt`、`json`、文字层 `pdf` 和粘贴文本。
- **双文件导入**：支持“题目文件 + 答案文件”自动匹配。
- **自动解析**：识别题号、题干、选项、答案、解析、题型和分区。
- **核对与修正**：支持导入预览、异常提示、手动修正、全文查找/替换。
- **原生版**：支持 DOCX 内嵌图片提取、材料题/共用题干和集中答案区等复杂格式。
- **Windows 桌面端**：支持 TXT、CSV、TSV、DOCX、XLSX 文件选择与共享解析，导入草稿在切换页面后保留，追加模式沿用目标题库的名称与分组。
- 原生解析器持续维护真实题库回归测试，复杂边界说明放在专项文档中。

### AI 辅助

- **AI 导入**：Android 原生版支持整理 / 核对 / 补解析，优先使用结构化题目结果。
- **单题 AI**：练习页可按需解析与追问，确认后保存解析。
- **临时参考答案**：原生版可选启用，默认关闭，不写回题库、不进入错题本。
- **接口**：Android 原生版支持 DeepSeek、OpenAI 兼容接口和自定义接口，可连接 Ollama / LM Studio。
- **题库增强**：Android 与 Windows 可对已保存题库批量补解析、核对题目，生成知识点、难度与标签建议；逐题核对确认后写入，支持停止和重试未成功题。
- **学习辅导**：按需逐级查看提示，提交后分析可能错因与复习建议；1–3 道变式题预览核对后另存独立题库。
- **Windows AI**：设置中配置接口、模型和密钥，练习页支持单题解析、追问、编辑解析草稿及确认保存。密钥使用当前 Windows 用户的 DPAPI 加密保护。

> AI 结果仅作辅助参考；使用外部 AI 服务时，题目文本会发送给你配置的服务商。API Key 不写入题库备份。

新增共享 AI 功能首期支持完整文字题；含题图、图片标记和完形填空的输入会明确提示当前能力限制。AI 建议不会自动替换标准答案或改变考试成绩；核对建议若修改题干、选项或答案，需确认使旧练习结果失效。生成期间编辑或删除原题后，旧建议不能再写回。

### 备份与跨端

- **本地备份**：支持完整数据备份和恢复。
- **旧格式兼容**：旧 JSON/ZIP 格式仍用于兼容迁移；图片题素材可通过 ZIP 保留。
- **WebDAV**：Android 原生版支持云备份与远程恢复，并可选自动备份。
- **密钥存储**：原生版 API Key 使用 Android Keystore 加密保存。

---

## 本地开发

先准备完整 JDK 17 或 21、Android API 34 SDK、PowerShell 7 和 Python 3，并设置 `JAVA_HOME`、`ANDROID_HOME`。从仓库根执行：

```powershell
$base = [IO.File]::ReadAllText((Join-Path (Get-Location) '.reports/drafts/refactor-baseline/baseline-sha.txt')).Trim()
if ($base -notmatch '^[0-9a-f]{40,64}$') { throw '缺少已验固定基线 SHA；请先按实施计划建立基线。' }
pwsh -NoProfile -File scripts/run-local-gates.ps1 -BaseRef $base -Fresh -Offline
./apps/android/gradlew.bat --project-dir apps/android :app:assembleNativeDebug --offline
./apps/android/gradlew.bat --project-dir apps/android :desktopApp:run --offline
```

`-Fresh` 强制重跑并拒绝旧测试 XML、缓存测试任务；不传时允许复用，但证据会单列。首次准备依赖后才使用 `-Offline`；需要联网解析依赖时省略它。`-SourceRoot` 可指定同一工作树的现有短路径别名，脚本会核对 Git 工作树身份并拒绝其他检出。`-Packaging` 另需 PATH 中已有 WiX 3 和 JDK 的 jpackage，只构建 EXE/MSI。每次结果、日志、测试统计和产物 SHA-256 留在 `.reports/drafts/refactor-validation/`，失败也保留证据。环境要求、固定基线与验收边界见[维护手册](docs/universal/维护手册.md)。

## 使用说明

### Windows 桌面版

Windows 桌面版随 Release 提供两种形式：

- **安装版**：运行 `ShitiQuiz-v0.9.23-windows-x64-setup.exe` 按向导安装。
- **便携版**：解压 `ShitiQuiz-v0.9.23-windows-x64.zip` 后运行 `ShitiQuiz.exe`，不需要安装，卸载时直接删除目录即可。

两种形式都内置 Java 运行时，数据都保存在 `%LOCALAPPDATA%\ShitiQuiz`。

> **未做商业代码签名说明**：当前 Windows 发行包未做付费可信代码签名，首次打开若出现 SmartScreen「Windows 已保护你的电脑」提示，可先核对 Release 附带的 `SHA256SUMS.txt`，确认无误后点击「更多信息 → 仍要运行」。PowerShell 校验示例：
>
> ```powershell
> Get-FileHash .\ShitiQuiz-v*-windows-x64-setup.exe -Algorithm SHA256
> ```

开发环境可从 `apps/android/` 启动或自行打包：

```powershell
./gradlew :desktopApp:run
./gradlew :desktopApp:createDistributable
```

如需 EXE/MSI 安装包，先安装 [WiX Toolset 3.14](https://github.com/wixtoolset/wix3/releases) 并把其 `bin` 目录加入 `PATH`，再执行 `./gradlew :desktopApp:packageExe` 或 `./gradlew :desktopApp:packageMsi`。

### Android 原生版

1. 安装 `*-native-release.apk`。
2. 在 **导入** 页面选择文件或粘贴文本。
3. 在 **核对页** 检查识别结果，必要时手动修正或使用 AI 辅助。
4. 选择 **练习、考试、背题** 等模式开始使用。
5. 错题、收藏、学习记录和智能复习会保存在本机。

### 数据备份建议

- **重要题库导入后**及时导出备份。
- **换设备、清缓存、卸载 App 前**先备份。
- 旧版 Web JSON/ZIP 与 Android 数据的迁移兼容仍在逐步验证；含图片题建议使用 ZIP。
- WebDAV 使用方式见 [WebDAV 云备份使用指南](docs/WebDAV云备份使用指南/拾题%20WebDAV%20云备份使用指南.md)。

---

## 导入格式与策略

推荐优先使用结构清晰的 `docx`、`xlsx` / `csv`、`txt` 或 JSON。旧版 `.doc`、`.xls`、`.xlsm` 建议先另存为新版格式。

基本流程：

```text
上传 / 粘贴
→ 自动解析
→ 识别预览
→ 人工核对
→ 导入题库
```

详细文档：

- [题库导入格式支持说明](docs/题库导入格式支持说明/拾题_题库导入格式支持说明.md)
- [题库导入策略与使用指南](docs/题库导入策略与使用指南/拾题%20题库导入策略与使用指南.md)
- [题目导入解析方法说明](docs/题目导入解析方法说明/拾题%20题目导入解析方法说明.md)
- [标准题库格式示例](docs/标准题库格式示例/标准题库格式示例.md)
- [Excel 通用模板](docs/标准题库格式示例/拾题_Excel题库导入通用模板.xlsx)

复制粘贴时可保留常见 Markdown 标题、选项列表和加粗答案标签；题号支持 `(12)`、`Question 12:`、`Q12.`，英文 `Answer:` 与 `Explanation:` 请分别成行。独立答案文件的多选支持 `A,C`、`A C`、`A；C`、`A/C` 等写法，仍按原题号核对匹配。

如果原始题库很乱，也可以先用 AI 做格式清洗，但建议只统一题号、选项、答案和解析格式，不修改题意、不编造答案。

---

## 下载与更新

- [最新 Release](https://github.com/qiqqqqq517/shiti-quiz/releases/latest)
- [全部 Releases](https://github.com/qiqqqqq517/shiti-quiz/releases)
- [CHANGELOG](./CHANGELOG.md)

后续正式发行目标为 Android APK 与 Windows 桌面发行包。近期功能变化以 Release 说明和 CHANGELOG 为准；旧 Web 发行包不再作为后续交付目标。

---

> 以下为开发者内容。

## 仓库结构

```text
shiti-quiz/
├── apps/
│   ├── web/                        # 旧 Web 源码，仅历史参考，不构建
│   └── android/                    # Android 工程
│       └── app/src/native/         # 原生 Compose 源码
│           ├── ai/                 # AI
│           ├── importer/           # 导入解析
│           ├── document/           # 文档识别
│           ├── security/           # 密钥存储
│           ├── state/              # 状态管理
│           ├── sync/               # WebDAV
│           └── ui/                 # Compose UI
├── docs/                           # 文档索引见 docs/README.md
├── test/                           # Android/共享核心回归与历史测试
├── assets/                         # 宣传素材
├── CHANGELOG.md
├── CONTRIBUTING.md
├── LICENSE
└── README.md
```

Android 工程当前只构建原生应用；WebView flavor 已退出目标构建。

| 目标 | 技术路线 |
| --- | --- |
| Android 手机 | Kotlin + Compose + Material3 |
| Windows 桌面 | Compose Multiplatform + JVM |

---

## 本地运行

### Android

```bash
cd apps/android
./gradlew :app:assembleNativeRelease
```

Windows PowerShell：

```powershell
.\gradlew.bat :app:assembleNativeRelease
```

Windows 桌面开发构建：

```powershell
cd apps/android
.\gradlew.bat :desktopApp:run
.\gradlew.bat :desktopApp:createDistributable :desktopApp:packageMsi
```
调试包：`.\gradlew.bat :app:assembleNativeDebug`。

提交前跑一遍本地门禁（共享模块单测、数据库迁移校验、Compose/桌面、Android 单测、外部解析器回归、夹具与依赖边界检查）：

```powershell
pwsh -File scripts/run-local-gates.ps1
```

改功能的入口与逐项验证对照表见 [维护手册](docs/universal/维护手册.md)。

---

## 测试与回归

解析器外部回归：

```powershell
.\test\native-parser-regression\run-external-regression.ps1
```

原生 JVM 单元测试：

```powershell
cd apps/android
.\gradlew.bat :app:testNativeDebugUnitTest
```

`test/web-*` 下的用例属于旧 Web 客户端，不纳入后续目标构建验证。

相关说明：

- [测试体系整理说明](docs/native/测试体系整理说明.md)
- [解析器回归测试说明](docs/native/解析器回归测试说明.md)
- [外部回归测试包说明](test/native-parser-regression/README.md)

---

## 开发状态与文档

历史开发计划已归档到 `docs/archive/`。当前已发布 `v0.9.23-native`（Android `0.9.23` / `versionCode 230`；发布 main/tag 提交 `1578e38`，受测产品 `3988601`）。

产品 `3988601` 的既有本地 Fresh + Offline + Packaging 为 16/16 门禁、913 项中 912 通过与 1 条件跳过，详见[历史验收记录](docs/testing/ui-performance-closeout-20261129.tdd.md)。这些是产品 `3988601` 的历史读数，不代表当前修复分支测试结果。后续 CI 修复分支已在本地针对性复验 Native 460 项（459 通过、1 条件跳过）、RaTeX 对照 1/1、Compose Desktop 201/201；Hosted CI run [46286769233](https://github.com/qiqqqqq517/shiti-quiz/actions/runs/46286769233) 的 attempt 2 已完成，7/7 jobs 通过（含 RaTeX 1/1 与 Linux Compose 201/201），结果与回执见[CI 修复回归记录](docs/testing/ci-acceptance-repair-20261130.tdd.md)。功能完成不等于正式验收，`fullAcceptancePassed=false`。真实旧库、设备文件往返、精确 Windows 候选安装生命周期与非空 GUI、在线服务、覆盖率和可信签名的待验边界及本地复验范围见[原生开发进度](docs/native/原生开发进度.md#工程与测试)。

- [文档索引](docs/README.md)
- [原生 Android 开发进度](docs/native/原生开发进度.md)
- [架构说明](docs/universal/架构说明.md)
- [解析器回归测试说明](docs/native/解析器回归测试说明.md)

---

## 参与贡献 / 提交反馈

欢迎通过 [Issue](https://github.com/qiqqqqq517/shiti-quiz/issues/new/choose) 提交 Bug、题库兼容问题、导入失败样例、功能建议或文档修正。

提交时请注明平台（Android 手机 / Windows 桌面），方便定位问题。

- [CONTRIBUTING.md](./CONTRIBUTING.md)
- [CHANGELOG.md](./CHANGELOG.md)

---

## 贡献者

感谢以下贡献者：

- [@jiesou](https://github.com/jiesou) —— Web 练习页单题 AI 解析/追问与 WebDAV 同步相关贡献
- [@anupamme](https://github.com/anupamme) —— 指出 AI API Key 明文存储问题并提供最小修复思路

---

## 许可证

本项目采用 `GPL-3.0` 开源。
