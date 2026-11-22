# 拾题 Android + Windows KMP 架构设计

日期：2026-11-21  
状态：设计已获用户确认，进入实施规划  
目标：保留 Android 手机应用并新增 Windows 原生桌面端，共享 Kotlin 业务逻辑与 Compose 界面；不构建网页。

## 背景与现状

当前仓库是单仓库项目。`apps/android` 只有一个 Android Gradle application module，使用 `native`、`web` 两个 flavor；原生代码位于 `app/src/native`。Android 原生界面已使用 Compose，但 UI 页面直接调用 `QuizRepository` 单例。`QuizRepository.kt` 同时处理 Compose 状态、题库/学习业务、SharedPreferences、本地文件、JSON/ZIP 备份和恢复。导入模型与解析器已经按包分层，但还依赖部分 JVM API。`apps/web` 是一套独立的大型 JavaScript SPA，目前不作为未来构建目标。

工作区在设计开始时已有数百项未提交变更，包含源码包名迁移、界面资源、文档及测试新增/删除。所有迁移必须保留这些现有内容，不能通过回滚、重置或全量覆盖来“清理”工作区。

## 目标

- 为 Android 手机和 Windows 桌面建立 Kotlin Multiplatform 工程目标。
- 共享题目/题库模型、导入解析、校验、判题、练习考试规则、学习记录业务、备份契约和主要 Compose 页面。
- 使用平台适配层封装 Android 与 Windows 的文件、凭据、图片、后台调度和启动能力。
- 保留已有题库、学习记录、错题、收藏、设置、图片和凭据安全边界；保留旧 JSON/ZIP 备份的导入能力。
- 通过解析器回归、数据库迁移、备份兼容、Android 与 Windows 编译和启动检查验证迁移。
- 不加入 Web/Kotlin JS/浏览器构建目标；旧 Web 源码暂保留为历史与数据格式兼容参考，不删除其文件。

## 非目标

- 不增加 iOS、macOS、Linux 或 Web 构建目标。
- 不增加云端账号、远端数据库或新的实时同步服务。WebDAV 继续传输备份归档，不直接同步数据库文件。
- 不改变题目解析规则、判题行为或备份语义来配合架构；需要的行为变更必须单独说明并加回归用例。
- 不在一次性“大爆炸”改写中替换全部页面和业务逻辑。

## 总体架构

```text
androidApp                         desktopApp (Windows/JVM)
    │                                      │
    └────────────── composeApp ────────────┘
                   shared Compose UI
                         │
             ┌───────────┴───────────┐
             │                       │
        shared:core              shared:data
   model/use cases/rules       SQLDelight/repositories
   parser/grading/validation   backup codec/migrations
             │                       │
             └──────── platform ports ┘
                 Android adapters / Windows adapters
```

`:shared:core` 不依赖 Compose、Android API 或桌面 UI。`commonMain` 放可移植模型、业务规则和用例；现有解析器中依赖 `java.text` 等 JVM 标准 API 的部分先迁入 Android 与桌面共同使用的 JVM 中间源集，只有不再依赖 JVM API 后才移动到 `commonMain`。文件系统、压缩包、图片解码、密钥存储和后台任务通过明确定义的接口接入，不从共享业务代码直接访问平台 API。

`:shared:data` 负责数据库、仓库实现、迁移和导入导出格式。SQLDelight 提供共享 schema/类型安全查询；Android 与桌面分别提供 SQLite driver。数据库事务是题库导入和备份恢复的写入边界。

`:composeApp` 负责共享 Compose 页面、导航、应用状态与主题。手机使用底部导航和紧凑布局，Windows 使用侧边导航及宽屏布局；业务页面与状态由共享层提供。`androidApp` 与 `desktopApp` 是轻量宿主，负责各自的进程入口、应用生命周期、窗口/Activity 和发行配置。

Android 与 Windows 平台端口至少包含：`FilePicker`、`AssetStore`、`CredentialStore`、`BackgroundTaskScheduler`、`PlatformHttpClient`、`AppPaths`、`CrashLogStore`。Android 继续使用系统文件选择器、Android Keystore 与 WorkManager；Windows 的凭据保护和任务调度实现须在发行包验证后选定，不能以明文配置替代系统保护。SQLite JVM driver 的运行库必须随 Windows 分发物一起进行启动验证。平台差异不得泄漏进共享页面或领域规则。

Gradle 模块的最终职责如下：

| 模块 | 职责 |
| --- | --- |
| `:shared:core` | 通用模型、解析/校验、答案判定、组题规则、练习考试与复习用例、仓库接口 |
| `:shared:data` | SQLDelight schema/queries、仓库实现、旧数据迁移、版本化 JSON/ZIP 备份与恢复 |
| `:composeApp` | Compose Multiplatform 页面、导航、主题、跨屏幕尺寸适配与共享 UI 状态 |
| `:androidApp` | Android APK 入口、Manifest、Android 平台适配及原生发布配置 |
| `:desktopApp` | Windows JVM 入口、窗口与系统适配、MSI/可运行发行包配置 |

Gradle/Kotlin/Android Gradle Plugin/Compose 插件必须锁定为彼此兼容的一组版本。版本组合在实施阶段以官方兼容说明和真实 Android/Windows 构建验证后一次性固定，不在架构设计中猜定版本号。

## 关键数据流

### 题库导入

平台文件选择器读取文件字节或文本，并交给共享导入服务；共享 parser 产生结构化候选、诊断与警告；Compose 页面呈现预览并允许人工修正；用户确认后，`:shared:data` 在单个数据库事务内写入题库、题目和图片引用。事务失败时，数据库回滚；迁移过程中复制的新图片作为未引用文件清理，不删除已有资源。

### 练习、考试与复习

共享用例从 repository 查询符合范围的题目并创建会话；Compose 页面只负责展示、输入答案和触发操作；共享判题规则产生结果；`:shared:data` 以原子写入方式保存答题结果、错题状态、收藏变化及学习记录。`QuizRepository` 先作为 Android 兼容 facade 保留旧 API，逐项将实现委派给新 use case/repository；屏幕迁移完成后再移除 facade。

### 备份与恢复

共享备份 codec 生成带 schema 版本的 JSON/ZIP 归档，图片按稳定资源 ID 打包。WebDAV 继续读写完整归档，不共享或上传 SQLite 文件。恢复先解析、校验 schema、迁移旧字段并检查图片，再在单个数据库事务中替换或合并数据；失败时回滚并保留之前数据库与可恢复的旧偏好数据。AI Key、MinerU Token、WebDAV 密码等凭据不进入题库导出、完整备份或日志。

### 平台能力

AI、MinerU 和 WebDAV 的请求经共享服务接口发起，网络实现由平台提供；敏感端点策略须在发请求前校验，HTTP 内网限制和 HTTPS 要求沿用现有行为。Android 自动备份使用 WorkManager；Windows 系统级自动备份和凭据保护作为独立平台验收项，核心数据库/导入/练习/考试/手动备份阶段不因其实现而阻塞。App 运行日志不得记录题库正文或凭据。

## 数据存储与兼容

- SQLDelight 持有两端共用的数据库 schema 与迁移脚本；Android 使用 Android SQLite driver，Windows 使用 SQLite JVM driver。
- 题库、题目、错题、收藏、斩题、练习/考试记录和普通设置均由共享 repository 操作。图片二进制放在应用私有资源目录，数据库保存稳定资源 ID、顺序和元信息。
- Android 首次升级时由 `LegacyAndroidPreferencesReader` 读取现有 SharedPreferences，解析并校验数据，再把全部可迁移数据和数据库版本标记放入同一个数据库事务。只有成功提交且数据完整性校验通过后才记录迁移完成。迁移前保留原 SharedPreferences；迁移异常不清空、不覆盖原数据，提供可读错误并允许重试。
- Windows 首次启动创建同一 schema 的本地数据库，不读取 Android 专属 preferences。两端通过同一个版本化 JSON/ZIP 归档互相导入导出。Windows MSI 必须运行验证 SQLite JVM driver 的本机运行库是否已随包分发。
- API Key、MinerU Token、WebDAV 密码采用 `CredentialStore` 接口；Android 实现基于 Keystore，Windows 实现使用系统凭据保护。凭据不跨端复制；用户在新设备单独配置。
- 旧 JSON/ZIP 与 Web 备份格式作为导入兼容源保留；不把旧 Web 应用或 WebView flavor 编入新 Android/Windows 目标。

## 迁移步骤

1. **基线与保护**：盘点当前工作区；运行当前解析回归与 Android 构建基线（仅当现有工程可构建）；保存基线结果。所有原有修改保持原位，不执行清理或重置。
2. **构建骨架**：增加共享 KMP、Compose UI、Android 宿主和 Windows 宿主模块；先确保 Android native 路径继续可编译，并能生成 Windows desktop 开发运行任务。网页 flavor 不再作为发布构建目标。
3. **模型与导入核心**：迁移 Question/QuestionBank/ImportResult 等模型、parser、scorer、validator 和纯判题规则；保留旧 API facade，外部 parser regression runner 改为依赖共享核心并继续比对全部既有 expected 样例。
4. **持久化与迁移**：建立 SQLDelight schema、查询和事务仓库；实现 Android SharedPreferences 一次性安全迁移、图片资源迁移、Windows 本地数据库初始化和备份 codec；先完成迁移/回滚/兼容测试。
5. **领域状态拆分**：把 `QuizRepository` 按 catalog、study session、wrong book/favorites、records/settings、backup 分成 use cases/repositories/state holder；逐批迁移页面调用，不一次性重写巨型文件。
6. **共享 Compose 页面**：按首页/题库、导入、练习考试、错题收藏记录、设置与备份顺序迁移；逐页接入 shared state。保持手机页面行为，新增适配 Windows 的导航、键盘、窗口尺寸、文件选择和交互。
7. **平台能力与发行**：补齐 Android/Windows 文件、图片、密钥、HTTP、日志、自动备份实现；生成 Windows MSI 和可运行分发目录；更新说明和 Release 构建，只保留 Android 与 Windows 产物。
8. **最终回归**：核心验收先覆盖共享测试、解析器回归、Android 构建、Windows 构建、导入/练习/考试/手动备份恢复；平台增强验收再覆盖 AI、MinerU、WebDAV 自动备份和 Windows 凭据保护。用 `apkstart` 启动其私有 AVD 后安装并启动 Android APK，运行 Windows 程序检查启动、数据迁移、导入、练习和备份恢复。设备或外部服务不可用时明确记录限制和可复验步骤。

## 错误处理与安全

- 数据库导入、全量恢复和偏好迁移必须事务化；失败时不留半套业务数据。
- 图片复制先进入临时资源路径，数据库成功后再晋升为正式资源；恢复失败时清理本次新增的临时文件，不影响现有文件。
- 迁移错误报告仅包含阶段、异常类型和不含敏感内容的简短说明，不输出题目文本、密钥、Token 或密码。
- 平台凭据适配器失败时向 UI 返回可恢复状态，不能退化为明文写盘。
- AI、MinerU 和 WebDAV 网络错误由共享错误模型传递给 UI；重试只针对明确可重试的请求，不重复提交不可幂等恢复。
- Android 历史备份字段按显式 schema 迁移，未知必需字段或损坏归档不得静默丢弃。
- 电脑端首次启动或数据库迁移失败时保留原文件并提供可复制诊断信息；调试信息不包含用户内容。

## 测试与验收

### 测试层级

- `:shared:core:commonTest`：模型归一化、解析、策略评分、校验、答案判定、抽题和复习规则。
- `:shared:data` 测试：SQLDelight repository 查询、批量导入原子性、恢复失败回滚、schema 升级和资源引用完整性。
- 迁移测试：使用脱敏的 SharedPreferences fixture 验证题库、错题、收藏、记录、设置和图片引用迁移；重复启动不得重复导入；异常注入不得删除原始数据。
- 备份兼容测试：Android 风格 JSON、Web 备份 JSON、ZIP 图片备份和旧版本 schema golden fixtures 双向导入导出；凭据扫描确认备份中不存在密钥字段。
- 外部解析回归：`test/native-parser-regression/manifest.json` 中已有样例及 expected 输出不变，runner 调用 shared parser。
- Android：debug/release 编译、现有 JVM/仪器测试、迁移与 APK 安装/启动检查。
- Windows：JVM desktop 编译、MSI/可运行包任务、启动/关闭、SQLite driver 随包加载、首启数据库、文件选择、题库导入和备份恢复冒烟测试；AI、MinerU、WebDAV 与自动备份作为增强能力独立验证。

### 验收条件

1. Gradle 构建图中 Android 与 Windows 为可交付目标，没有 Web、JS、WebView 壳构建目标。
2. Android native 可编译并保持应用标识、主要行为和现存用户数据迁移。
3. Windows MSI 或可运行发行包可生成并在本机启动，窗口布局适配桌面。
4. 现有解析回归样例全部通过，备份交换样例双向通过。
5. SharedPreferences 迁移成功、重复启动幂等；注入迁移/恢复失败时原数据仍可恢复。
6. 核心验收：题库导入、普通练习、考试、错题复习、收藏、学习记录、手动备份恢复和图片题主流程在两个目标端可用。平台增强验收：AI、文档识别、WebDAV 云端备份、自动备份与凭据保护分别有对应实现和验证结果。
7. 凭据不写入数据库导出、归档或日志；网页端没有参与构建。
8. 自动化测试与本机设备/桌面验证结果分别报告，不把编译通过当作设备验收。

## 主要风险与控制

| 风险 | 控制措施 |
| --- | --- |
| KMP/Compose 插件与当前 Kotlin 1.9.24、AGP 8.5.2、Gradle 8.7 不兼容 | 在构建骨架阶段验证官方兼容矩阵，统一锁定版本后再迁移源码 |
| `QuizRepository` 混合职责过多，直接搬迁会放大回归面 | 先 facade 包装，再按业务边界逐块委派；parser golden regression 每阶段必跑 |
| SharedPreferences 到 SQLDelight 迁移可能损坏用户本地数据 | 原偏好保留、事务导入、完整性核验、幂等标记和失败重试 |
| Compose Android 页面混有 Android-only API | 通过 `expect/actual` 或平台端口适配；common 页面不直接引用 Context/Activity |
| Windows 自动备份、凭据保护及 SQLite JNI/本机运行库与 Android 行为不同 | 独立平台 adapter；Windows 安装包启动验证 SQLDelight SQLite driver，并分别测试凭据保护和任务调度 |
| 当前工作区已有大量未提交变化 | 所有变更仅增量修改，禁止 reset/clean/restore 整个工作区；构建和脚本限于目标输出目录 |

## 参考文档

- Kotlin Multiplatform 源集与平台代码边界：<https://kotlinlang.org/docs/multiplatform/multiplatform-discover-project.html>
- Compose Multiplatform Android/JVM Desktop 共享 UI 与 Windows 分发配置示例：<https://github.com/JetBrains/compose-multiplatform/blob/master/examples/imageviewer/desktopApp/build.gradle.kts>
- SQLDelight 多平台 SQLite drivers：<https://sqldelight.github.io/sqldelight/latest/multiplatform_sqlite/>
- SQLDelight 事务：<https://sqldelight.github.io/sqldelight/latest/multiplatform_sqlite/transactions/>

