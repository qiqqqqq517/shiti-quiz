# 独立验收后的整合与收口证据（2026-11-28）

本轮依据独立验收的“有条件通过”结论，接续[最终实施方案](../superpowers/plans/2026-11-27-shiti-refactor-final-plan.md)与[此前受测矩阵](final-plan-completion-20261128.tdd.md)。此前 755 项与 15 门禁读数只归属于其受测提交，不自动作为本轮整合代码已验结论。本文记录本地整合；真实非空历史库、设备、hosted CI、安装和签名验收仍未完成。

## 代码来源与保全

- 整合工作树：`C:\Users\30458\.codex\worktrees\shiti-final-interaction\拾题`（`Y:`）；分支 `codex/acceptance-closeout-20261128`，从 `codex/9@10aa9f11` 建立。
- `ad00d42` 合入 `origin/main@529d8b7`，保留 hosted instrumentation 的 KVM 硬件加速配置。未推送、未运行 hosted CI。
- 主目录合入前为 `D:\01项目\拾题` 的 `main@2728e78` 加原有未提交续修。`.reports/drafts/acceptance-closeout-20261128/main-preserved.json` 保存 1212 个文件指纹、147 个状态字段，以及 `git ls-files --stage -z` 的逻辑暂存清单 SHA-256；该值不代表原始 index 文件字节。
- 原主目录源码已保存为独立分支 `preserve/main-wip-before-integration-20261128@f44b756ed0a47975d92ee19ecb81648cc7eb4051`。逐文件复验的 `main-preserved-source.zip` 为 154132001 字节，SHA-256 `c171edb533cc7eb4355ea5977113e74e575e334f4b51eef8bbbf4a8512700918`。
- 诊断树 `X:` 仍是 `codex/shiti-refactor-20261127@def9e0e` 加未提交修复；同目录 `diagnostics-preserved.json` 保存 1217 个文件指纹、150 个状态字段及逻辑暂存清单指纹。
- 独立只读核对覆盖 D 的 111 个 tracked 修改与 37 个新增文件，共 148 个文件。原审阅时为 82 个同路径相同、11 个搬迁相同、6 个仅 `AnswerTokenParser` 导入变化、49 个语义差异；加入后续 `StudySetupPanel` 范围保存和 `QuestionBankStore` 类型计数后，最终复核为 80/11/6/51。路径映射后无缺失文件，确认未承接的业务项为 0；被提取实现的新文件须完整提交。逐路径承接表见 `.reports/drafts/acceptance-closeout-20261128/main-wip-mapping-review.md`。
- `main-merge-preview.log` 首个空行前实际列出 36 个冲突路径（此前协作约称 37，已更正）。合流保留已核对的 Y 模块布局、COMMIT 恢复、原子保存及新门禁，并在历史中保留原续修快照；不回灌旧生命周期实现。
- `python .reports/drafts/acceptance-closeout-20261128/preserve_worktrees.py verify` 已确认合入前两树的文件、HEAD、status 和逻辑暂存清单未变；原 index 字节无独立基线，不作字节未变声明。

## 用户行为与验收项映射

| 验收项 | 需要证明的行为 | 本轮证据与状态 |
| --- | --- | --- |
| N-01 | 下载交给系统选择器后，Activity 重建、取消、复制失败、进程恢复和缓存清理均不丢待保存文件；成功或明确取消后释放 | `a1456d5`/`835bfff` 生命周期修复；`243e43d` 两项卡片业务 RED → `56a4c9f` GREEN。完整 WebDAV 22/22，通过真实页面语义树验证卡片清除 |
| IA-01 | 缺失/空白 ID 的历史记录在列表重读、详情读取和旧数据重放中保持稳定身份 | `0724b41` 四项真实业务 RED → `9e867a0` 修复；新回归 4/4，原记录唯一性 11/11、StudyStore 7/7，共 22/22。存量补正保留原 payload、entry_key 和 position；新旧导入使用同一确定性 fallback |
| 阅读判断临时参考 | 无显式选项的阅读判断子题可使用严格校验的临时参考，不写回标准答案 | 真实业务 RED 后，`diagnostics-final-green.log` 临时参考 10/10 |
| 复合判断核对 | 判断子题不能再添加第三项 | 抽出编辑器并禁用判断题“添加选项”；此为有意行为修正，非纯移动 |
| B2 与 Android 首页 | 持久化根枚举仍为 Home；兼容中间版本 Study；首页按考试/当前练习/已存进度/直接开始/空状态决定动作 | `a1456d5`、`b0a67fa` 检查点；首页 5/5、路由 3/3 通过 |
| B4/B5 | 当前范围、题型、模式、分组、优先未练与无限随机会话契约一致；旧进度不假冒时间顺序 | Android StudyBoundary/HomeLaunch 28/28；桌面最终七类定向 36/36，覆盖续练选择、无限批量、结束保存失败重试和摘要操作 |
| 0.1/0.2/F1 | 编译器和构建逻辑版本集中；夹具只加入各自测试源集 | `c3d5602`；离线 Gradle help 退出 0，35 秒，fixture source-set 告警消失 |
| 0.3/F4/F5 | BAT 无 BOM，PR 模板步骤号正确，文档索引链接最新验收证据 | tracked BAT 无 BOM；Fresh 卫生检查通过，43 个本地文档链接均有效 |
| E1/E3 | 按职责减少既有大文件，保持 UI 数据边界且新增文件不超过 400 行 | 已提取 NativeStudyModels、PracticeExitDialog、CompositeQuestionReviewEditor、HomeWorkspace/RecentActivity；最终 Fresh 依赖边界及编译测试通过 |

## RED、GREEN 与检查点

原始日志和 XML 保存在 `.reports/drafts/acceptance-closeout-20261128/`，不把旧 XML 当新执行结果。

- `route-reading-red.log` 首次止于夹具的非泛型 Robolectric API 误用，不计业务 RED。
- `diagnostics-red.log`：25 项运行、13 项失败。阅读判断 1 项复现空答案；WebDAV 管理器 8 项失败，含清理/互斥业务断言和缺少交接 API。Activity 1 过、3 项止于 `awaitPicker` 与帧调度，后者不计生命周期时序复现。
- WebDAV 夹具改用每个 Activity 的 Recomposer、BroadcastFrameClock 与主 Looper dispatcher。`webdav-green-xml/`：原 manager 8/8、生命周期 8/8、Activity 4/4 通过；实现提交 `835bfff`。
- 首页缺少 `HomeStudyEntry`/`homeStudyEntry`/`resumeHomePractice` 的编译期 RED 保存在 `home-launch-api-red.log`。实现后初次 57 项运行仍有 2 项首页失败，空 preferred types 的回退修正后，`preferences-red-xml/` 保存首页 5/5 GREEN。
- `random-continuation-red.log` 与 `random-red-xml/`：12 项运行、5 项失败，具体为 3 项缺少无限工厂/追加 API、2 项 savedAt/legacy 排序契约；旧小题数值不能代表最近时间。
- `preferences-pending-ui-red.log`：首页 5 过；Android 两项业务 RED，分别为 `batch_review` 被重置为 `instant_feedback`，以及当前范围无所选题型仍启动练习。另 2 项 WebDAV 新测试止于 `setup(null)` 的 Bundle NPE，不计业务 RED；已修正夹具，仅非空 Bundle 走恢复启动。

- `pending-card-valid-red.log`：夹具修正后两项均在“持久 owner 已清除时，savedState 恢复不得遗留不可操作的待保存卡片”断言失败，属于有效业务 RED。`diagnostics-final-green.log` 与同名 XML 目录：WebDAV 22、首页 5、路由 3、临时参考 10，共 40/40 通过；卡片修复提交 `56a4c9f`。
- `continuation-atomic-red.log`：2 项缺少同事务保存入口的有效 RED；`d0720c0` 测试检查点 → `17e6fe8` 实现。`continuation-atomic-green.log` 与同名 XML 目录：原子保存 2/2、既有 StudyStore 7/7 通过。失败用例通过 SQLite `BEFORE INSERT` 触发器真实拒绝元数据写入，验证进度和元数据均回滚。

- `home-continuation-final-red.log`：4 项中 1 项真实业务 RED，无效旧候选遮住后续有效候选；`1bef6fa` 为测试检查点，`9fa93a3` 实现候选先过滤再选择，`home-continuation-final-green.log` 4/4。
- `android-random-final.log`：StudyBoundary 23/23、HomeLaunch 5/5，共 28/28；保留即时/批量模式、当前范围/题型、跨轮重复作答与仅提交计数。无会话时 `currentPracticeQuestion()` 沿用历史预览回退，测试改验实际无限会话未启动和 `practiceQuestions` 为空，不改变该 API。
- `unlimited-ui-red-valid.log`：3/3 在真实 Compose 控件断言失败，分别为批量尾题仍可下一题、没有下一组、答题卡按草稿计数；`787253f` 检查点。`random-exit-red.log`：缺少随机结束确认的有效 RED，检查点 `c9789ca`。
- `random-exit-green.log` 与同名 XML：无限 UI 4/4、整应用 DesktopUiFlow 7/7，共 11/11，包含确认结束与数据库/组合重开后五次作答不覆盖。通用“按范围练”实际使用 `ALL`，旧 `BANK:<id>` 断言改验 `ALL`；没有把旧测试假设作为生产缺陷。

- `desktop-random-exit-final.log` 与同名 XML：RandomExitPersistenceUiTest 4/4、UnlimitedPracticeUiTest 4/4、DesktopUiFlowTest 7/7，共 15/15。真实 SQLite 临时触发器拒绝部分记录写入后，原会话留页；解除故障点击重试仅保存一条 total=1 记录；错题重练和未答补做均进入有限会话，保留原记录，摘要收藏数量正确。
- `missing-record-id-red.log` 与 XML：四项均在稳定身份/详情可达断言真实失败，测试检查点 `0724b41`；`missing-record-id-green.log` 与 XML：4+11+7=22/22。实现 `9e867a0` 通过 `normalized_missing_record_ids_v1` 标记在迁移事务内补正已归一化存量，新旧 JSON 缺失/空白 ID 使用同一 UTF-8 长度/HEX fallback，显式 ID 优先并使用 first-free collision 后缀，原 payload 与顺序保留。
- 边界预检实测拦住新增 HomeSnapshot 选择器的 Store 类型依赖；将选择器改为 banks、有效题型数量、元数据和旧进度的纯值参数，数据库读取仍在原快照装配事务内；未扩充门禁豁免。

- `desktop-freeze-final.log` 与同名 XML：首页续练 4、首页快照 4、续练模型 4、无限队列 9、整应用 UI 7、无限 UI 4、随机退出持久化 UI 4，共 36/36。首页选择器纯值化后行为回归与边界检查（工作树、暂存树）均通过。

- 首次 Fresh `20261128-151427-46d569` 绑定 `cfa4ac13`，前五门禁通过、Shared-six-tests 停止，shared/data 107 项中 5 失败：4 项发现缺 ID 新标记未随 Canonical 主存储首次迁移初始化而多写一次，1 项要求保留 UUID 格式。原 30 份新 XML、5 个失败及源码清单保存，不将该轮称为完整通过。后续将缺 ID 身份改为固定 UTF-8 命名空间的确定性 name-based UUID（保留原格式），并把补正初始化统一到 `markMigrated()`；原 NUL/重复 ID 的 HEX fallback 协议保持不变。

- 修正后 `record-compatibility-green.log`：MissingRecordId 4、RecordIdUniqueness 11、StudyStore 7、CanonicalStateStore 11、NormalizedStudyState 10、StudyReadProjection 6，共 49/49 GREEN；未再重写既有状态的迁移标记，摘要缺 ID 仍是可达的稳定 UUID。

## 本地验证环境与门禁自证

JDK `D:\Android\jdk21\jdk-21.0.13.1+2`，SDK `D:\Android\SDK`，Gradle 8.7；沿用现有 Kotlin/AGP 版本，全部真实 Gradle 串行执行，4 GiB 堆和 2 worker。

- `gradlew.bat --offline --console=plain help`：退出 0；不再出现 `desktopTestFixtures can't depend on desktopMain`。既有 KMP/AGP 兼容性与 Gradle 弃用告警保留。
- 设置正确 JDK 后，`python scripts/tests/test_local_gates.py`：19/19 通过，61.689 秒。首次继承 JBR25 时的环境拒绝保留在原失败日志，不计产品缺陷。
- `pwsh -NoProfile -File scripts/tests/changed-gates.Tests.ps1`：45/45 通过。
- `pwsh -NoProfile -File scripts/check-boundaries.ps1 -BaseRef 2728e7858a1925fff5314a9d066fca58016c4382`：当前预检通过。
- 最终 Fresh 离线矩阵 `20261128-152003-b2a483`：15/15 通过，439.4 秒；受测 `25e8630e4c0e9adfe542722cd36197587a285145`，源码清单 1284/1284 项指纹未变。全部 141 份 XML 为本轮新生成，九模块 `reusedXml=0`，`reusedTestTasks=[]`；独立复核回执 `independent-evidence-verification.json`。
- 真实命令：`pwsh -NoProfile -File Y:\scripts\run-local-gates.ps1 -SourceRoot Y:\ -BaseRef 2728e7858a1925fff5314a9d066fca58016c4382 -Fresh -Offline`；受测根保持同一 Y 工作树，未清理缓存、未跳过失败目标取得通过。
- 除本文最终证据更新外，受测后没有生产源码变更。主分支采用 `--ff-only` 汇入受测历史和仅补本文的后续文档提交，保留原 WIP 快照与 KVM 上游祖先；具体目标 HEAD、stash SHA 和删除分支列表见 Y 工作树的 `main-integration-result.json`。
- 文档索引与本文 43 个本地链接按 URL 解码后全部有效；唯一 tracked BAT 无 UTF-8 BOM；卫生、依赖边界及双快照空白检查均已通过。

### 本轮测试读数

| 模块 | 总数 | 通过 | 失败/错误 | 条件跳过 | 新 XML |
| --- | ---: | ---: | ---: | ---: | ---: |
| shared/application | 5 | 5 | 0 | 0 | 1 |
| shared/importer | 39 | 39 | 0 | 0 | 7 |
| shared/core | 28 | 28 | 0 | 0 | 4 |
| shared/data | 107 | 107 | 0 | 0 | 18 |
| shared/ai | 42 | 42 | 0 | 0 | 1 |
| shared/cloud | 14 | 14 | 0 | 0 | 2 |
| composeApp | 169 | 169 | 0 | 0 | 39 |
| desktopApp | 7 | 7 | 0 | 0 | 3 |
| app | 393 | 392 | 0 | 1 | 66 |
| 合计 | 804 | 803 | 0 | 1 | 141 |

唯一跳过为 `LatexComparisonBankTest.opensBothBuiltInBanksInOrderWithoutReimporting`，因本变体 `LATEX_COMPARISON_ENABLED` 未启用而触发既有 `assumeTrue`。解析器样本对照另外 73/73 通过，不混入上述测试总数。

### 本轮构建产物

| 产物 | 字节数 | SHA-256 |
| --- | ---: | --- |
| Debug APK | 34022930 | `2f78e3b31b9767a052b50313094c3de8e080baa2be4a313b30ec2736e736ac31` |
| 未签名 Release APK | 11196344 | `1082e556dedbf292b7e5a4926ec1a27b2a6940e824eb560414b6fe36a888108b` |
| Desktop JAR | 63888 | `f1d411ee56b9bc9d71a7ce2ef8b5573d15698cf1861d717e015b31d3130ea95d` |

双变体 Lint 无 Error/Fatal，构建产物时间均晚于本轮启动时间。JAR 为构建产物，不等同于桌面安装包或已签名发行物。

## 仍需真实样本与外部环境

- P5 现有真实 Windows v1 库为 question/question_bank/legacy_state 全空，不能满足“question 非空”。A3/D 真实历史内容升级与双端字段对照继续未完成；合成夹具、空库与原 `databases/1.db` 不能替代。
- 本轮本地测试和构建不证明物理真机、hosted CI、Windows 安装/升级/卸载、签名发布或在线 AI/MinerU/WebDAV 服务已验。WebDAV 的进程恢复测试是持久文件/偏好与管理器重建模拟，非真机杀进程。
- 当前 PATH 未找到 WiX 3 的 `candle.exe`/`light.exe`，未请求 `-Packaging`；不宣称本轮 EXE/MSI 已重建，也不安装其他工具来掩盖此边界。
- 覆盖率未新增测量；用例通过数不等于 80% 覆盖率，不声称已达到新覆盖率目标。
- 用户已明确授权“整理分支，汇入主分支”。已按 `--ff-only` 汇入本地 main；本工作树受测实现后的变动仅为本文档证据补全。原 WIP 保存在 `stash@{0}`（`ce997f2b3e9212e264353df29a7b1f5df96bc367`）、独立 preserve 分支和源码 ZIP 中，已对拍父提交、原逻辑暂存树及 tracked/untracked 并集。
- 原有 5 个 `release/` 发布文件在 stash 撤回 WIP 忽略规则后暂时显现；守卫据此停在快进前。它们通过同盘受忽略目录暂存、记录原始字节/SHA-256，快进后全部原路径放回且指纹一致；未清理或覆盖这些安装物。回执为 `ignored-release-preservation.json`。
- 已安全删除 5 个已合并且空闲分支：`codex/9`、`codex/shiti-final-interaction`、`fix/disable-pages-auto-deploy`、`fix/github-pages-token-permissions`、`codex/acceptance-closeout-20261128`。保留 main、原 WIP preserve 分支和被 X 工作树占用的诊断分支；X 的 1217 项指纹、HEAD、status 和逻辑 index 复核不变。
- 当前 main 工作区干净，未推送、未发布；本地验收通过仍保留以上真实样本和外部环境的验收缺口。
