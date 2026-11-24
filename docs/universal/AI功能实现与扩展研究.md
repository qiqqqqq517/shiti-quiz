# 拾题 AI 功能实现与扩展研究

研究日期：2026-11-21。研究对象为当前工作区的 Android 原生端与 Web 端，包含尚未提交的改动；不代表已发布 APK 或线上站点的行为。

本次以源码核查、现有离线回归和官方接口文档为依据，未连接真实收费 AI，未验证真机交互或模型解题准确率。研究过程中保留既有代码改动，仅新增本报告并补充文档索引。

## 1. 主要结论

1. **现有 AI 已覆盖导入与练习的主要辅助环节。** 两端都具有文本整理、导入核对、补解析、单题分析、追问及人工保存；原生端还有识别成题、导入补答案和无答案题临时参考。下一步的重点是提高结果可靠性，并将能力扩展到已保存题库和学习复盘。
2. **双端是分别实现的客户端直连方案。** 原生经 `ShitiAiClient`，Web 经 `requestAiChatV99`，请求用户配置的 OpenAI 兼容服务。当前没有供这两条调用链使用的统一应用 AI 后端，也没有已落地的共享 AI 运行时代码。
3. **应先解决保存与结果采纳问题。** 当前 Web 单题 AI 回归出现保存相关失败；另外，两端存在风险标记未完整参与采纳判断、部分结构化识别失败原因未向用户呈现等缺口。增加新入口会放大这些问题。
4. **“支持图片题”和“支持完形填空”不等于 AI 已支持。** 题库模型已经具有图片、`CLOZE/clozeItems`，但 AI 请求不发送图片，核心提示词和结构化协议仍主要围绕五类题。现阶段应对不完整上下文明确阻止或降级处理。
5. **建议保持本地优先和用户自配服务。** 优先复用现有本地校验、人工预览、题目版本检查及备份结构；暂不因增加 AI 功能而强制引入账号、云数据库、向量库或平台代付服务。

## 2. 当前能力清单

| 场景 | Android 原生端 | Web 端 | 当前边界 |
| --- | --- | --- | --- |
| 原始文本整理 | 已有，结构化结果优先，必要时文本清洗后重解析 | 已有，支持全部/选中文本 | 结果进入导入预览，不等于已保存题库 |
| AI 识别成题 | 有独立 `recognizeQuestions` 路径 | 原始文本整理可直接返回结构化题目 | 原生需补齐部分失败项提示 |
| 导入核对 | 生成题型、答案、解析等建议，供采纳 | 按范围分批生成建议，逐题采纳/忽略 | 不应将生成建议等同于验证答案正确 |
| 批量补解析 | 可写入导入预览草稿 | 先保存为内存建议，采纳后修改预览 | 两端采纳方式不同 |
| 导入补答案 | 有，只补完全无答案题，不覆盖已有答案，排除 CLOZE | 未见对应独立正式流程 | 原生缺少对风险标记的完整门禁 |
| 编辑器补解析 | 统一 `AiAnalysisFillPanel`，用于多个编辑入口 | 导入建议可先填入编辑框再保存 | 仍需人工保存 |
| 练习单题分析 | 有 | 有 | 答题后/揭晓后等阶段按需触发 |
| 连续追问 | 有，返回对话回复和完整解析草稿 | 有，相同设计 | 对话与可保存解析分别处理 |
| 保存 AI 解析 | 用户确认后写回来源题库及关联快照 | 用户确认，带指纹检查、旧解析覆盖确认和失败回滚逻辑 | Web 当前保存链存在已复现回归，见第 5 节 |
| 无答案题临时参考 | 默认关闭，仅用于本次练习判定 | 未见对应能力 | 不回写题库，不据此修改错题本 |
| 本地/内网模型 | 支持兼容接口和受限 HTTP 私网访问 | 有 Ollama、LM Studio、内网模型配置与诊断 | 浏览器受 CORS、混合内容和本地网络权限限制 |
| 图片理解 | 未发送图片数据 | 未发送图片，单题分析发现有图时强制低置信与复核 | 尚无完整视觉解题能力 |
| 知识点建议、错因分析、分层提示、变式题、RAG | 未发现完整业务闭环 | 未发现完整业务闭环 | 属于后续扩展，不应标作现有能力 |

主要源码位置：原生 `ShitiAiClient.kt:90–397`、`ImportScreen.kt:338–610`、`PracticeScreen.kt:734–1072`；Web `app.js:515–960`、`:8477–8693`。文件路径速查见第 11 节。

## 3. 实现结构与调用关系

### 3.1 Android 原生端

```text
MeScreen / QuizRepository 配置与密钥引用
                     ↓
ImportScreen / AiAnalysisFillPanel / PracticeScreen
                     ↓
ShitiAiClient：各任务输入、提示词、请求、JSON 解析
          ↓                         ↓
AiPrompts                  AiEndpointPolicy → OkHttp
                                    ↓
                         用户配置的模型服务
                                    ↓
结构化校验 → 导入草稿/建议/单题会话 → 人工确认 → QuizRepository
```

- `ai/ShitiAiClient.kt`：核对、补解析、补答案、识别、整理、单题分析与追问；内部集中发送 Chat Completions 请求。
- `ai/AiPrompts.kt`：不同任务的系统提示词及约束。
- `ai/AiEndpointPolicy.kt`：地址规范化、私网 HTTP、DNS/实际连接地址、代理和跳转限制。
- `ui/screens/ImportScreen.kt`：批任务范围、分批、停止/继续、建议和导入草稿编排；目前承担较多业务逻辑。
- `ui/screens/PracticeScreen.kt`：单题会话、临时参考答案、追问、保存前的选项映射。
- `state/QuizRepository.kt`：设置、题库和学习状态、解析回写与持久化。
- `security/AiApiKeyStore.kt` / `SecureSecretStore.kt`：将 Key 与服务商、地址、模型关联保存；Keystore 管理加密密钥，密文位于 `noBackupFilesDir`。

**MinerU 是另一条任务链：** PDF → 上传/轮询/下载 → Markdown 与图片提取 → 人工绑定 → 导入草稿 → 本地规则解析或 AI。它不走 `ShitiAiClient`；不能把文档识别成功理解为模型已理解题图。其任务恢复、取消接线可供 AI 任务借鉴，但 Token 和网络策略应继续分开。

### 3.2 Web 端

```text
AI 设置 → 原文整理 / 导入核对与补解析 / 单题分析与追问
                                    ↓
                         requestAiChatV99
                                    ↓
                   fetch → 用户配置的兼容模型服务
                                    ↓
             校验与题目指纹 → 内存建议/会话 → 人工采纳
                                    ↓
                 saveAiSingleAnalysisV613 / 导入保存
                                    ↓
                     saveSilent → LocalStorage
```

主体集中在 `apps/web/app.js`，目前没有独立的 AI 模块目录。原文整理与预览批处理具有互斥控制；单题会话已有 requestId、owner、题目指纹和迟到响应隔离，不应重新实现一套平行状态系统。

已有 `AbortController` 超时/取消，单题切题和新练习轮次会隔离或清理会话。后续主要补强错误分类、任务持久化和边界测试，而非从零建设取消机制。

### 3.3 现有接口和任务边界

| 项目 | Android 原生端 | Web 端 |
| --- | --- | --- |
| 请求形态 | 非流式 Chat Completions，`temperature=0.1` | 非流式 Chat Completions，`temperature=0` |
| 结构约束 | 提示词和 `outputFormat` 示例，客户端手工解析/校验 | 默认尝试 JSON mode；400/422 时移除 `response_format` 重试一次；追问直接不带该参数 |
| 常规批量 | 默认 20，设置约束 5–100；补解析/补答案每批最多 10 | 核对默认 20、补解析默认 10，单批 1–30，单任务最多 200 |
| 超时设置 | 默认 60 秒，15–180 秒 | 默认 120 秒，10–600 秒 |
| 原文字数 | 整理默认 30,000，配置 5,000–80,000；识别路径对答案文本计数不完整 | 选中原文最多 50,000 字；另附已有题目与警告 |
| 停止 | 停止后续批次；未接入当前同步 HTTP Call 的主动取消 | AbortController 可取消当前请求 |
| 失败后继续 | 已完成结果保留，可继续剩余批次 | 已生成建议保留；尚无持久化断点任务 |
| 多轮上下文 | 每轮发送全部历史，未见摘要压缩/总 token 预算 | 最多保留 12 轮，完整追问 payload 有字符限制 |
| 输出预算 | 除连接测试外未设置生成 token 上限 | 除连接测试外未设置生成 token 上限 |
| 可观测性 | 未消费 `usage`、`finish_reason` 或 `refusal` | 未统计 usage/token/费用；未完整处理终止原因 |
| 重试 | 无应用层 429/5xx 退避 | 无 429/5xx 退避；内容回退与网络错误还需分开 |

这些是客户端当前设置，不是服务商上下文窗口、配额或计费保证。字符数上限也不是实际请求 token 上限，题目快照、答案原文、警告和历史对话都可能增加上下文。

## 4. 已有数据基础：可复用，但要补来源记录

双端题目模型已具有：

- 内容：题干、选项、答案、解析、图片、多空答案、完形填空子题。
- 元数据：`subject`、`grade`、`difficulty`、`knowledgePoints`、`tags`。
- 来源与审核：`source`、`sourceFileId`、`version`、`reviewStatus`、`aiConfidence`、`warnings`。

原生定义见 `ImportModels.kt:5–29`，序列化见 `QuizRepository.kt:6376–6386`；Web 规范化见 `app.js:1240`、`:1321`。知识点/难度建议应复用这些字段，经确认后写入，不需要再建一套同义字段。

但现有字段不等于完整的 AI 审计链。建议先在建议/任务记录上补充 `provider`、`model`、`promptVersion`、`contractVersion`、`generatedAt`、输入内容摘要、采纳时间和人工核验状态；采用向后兼容的旁路记录，确有跨端同步需求再升级备份协议。

注意：题目 `aiConfidence` 为数值，单题运行结果的 `confidence` 为 `HIGH/MEDIUM/LOW`。二者不能直接混写，且模型自报置信度不能解释为经校准的答题正确概率。

现有“智能复习”是本地规则调度，按照掌握状态和 1/3/7/15/30 天等间隔安排到期题，不是大模型决策。后续 AI 可解释错因、生成复习提示；到期时间、组题和统计仍宜保持可复现的规则计算。依据：`QuizRepository.kt:1544–1608`、`:5443–5470`。

## 5. 先于扩展处理的问题

以下优先级针对继续开发的顺序，不代表本次已经修复。所有结论均以当前工作区为范围。

### P0：Web 保存解析出现集成回归

现有 25 项单题 AI 浏览器回归有 9 项失败：6 项涉及内存题库解析自动增加“答案：A。”前缀，导致题库和练习快照不一致；3 项涉及保存简答题解析时，同库另一道图片题的内存题干换行被改为空格。

已定位的调用链：

```text
saveAiSingleAnalysisV613 只对目标解析与关联快照做 patch
  → saveSilent
  → replaceInMemoryState(merged)
  → upgradeState
  → 对所有题调用 normalizeQuestion
  → 补答案前缀 / 清理题干空白，同时替换题库对象
```

依据：`app.js:226–238`、`:1315–1318`、`:6696–6742`、`:8214–8216`、`:8672–8689`。`git diff` 表明保存后重新替换/升级内存状态属于当前既有未提交改动。

对照实验仅在本地静态服务的内存响应中将 `saveSilent` 换回 HEAD 实现，同一套用例变为 25/25 通过。未改磁盘源码或测试夹具，这只是定位证据，不构成修复。

应区分内存与持久存储：当前实现先把 `merged` 写入 LocalStorage，再规范化内存。本次直接证实的是保存后内存题库、练习草稿及已写存储之间可能不一致，以及其他题的内存格式变化；没有证明首次保存已经把图片题换行变化写入持久存储，后续再次保存的影响仍需专项验证。

建议将“导入/旧数据升级的规范化”与“普通局部保存”拆清边界，保证保存本题解析不会改其他题，也不会使练习引用与题库内容分叉。继续保留多标签页合并和冲突保护，不能直接以删除并发保护作为正式修复。

### P0：统一采纳门禁，不能只相信提示词

- **Web 核对：** `raw.canApply!==false && meaningful` 允许省略 `canApply` 的结果被采纳，且未强制 `risk='cannot'` 禁止采纳。已用内存 VM 复现：`{id:'safe-id',risk:'cannot',suggestedAnswer:['B']}` 会得到 `canApply:true`。依据：`app.js:856–864`、`:900`。
- **原生补解析/补答案：** 结果模型已有 `needHumanReview/confidence`，答案还有 `warning`，但批处理主要检查解析非空或原题无答案，随后写入导入预览草稿。依据：`ShitiAiClient.kt:589–599`、`:651–657`；`ImportScreen.kt:466–517`。

这不等于原生自动覆盖已保存题库或已有答案。问题是预览草稿没有完整保留/执行风险门禁，可能让用户漏看不可靠结果。

建议：对无法判断、上下文不完整、需人工复核的结果保留独立建议和原因；显式允许且本地跨字段验证通过后才开放一键采纳。补答案继续保持“原题完全无答案”约束，覆盖已有内容必须单独确认。

### P0：避免部分失败变成静默漏题

原生结构化解析会跳过不合格题并记录 `structuredValidationIssues`；`recognizeQuestions` 只要求剩余题非空，随后将 `structuredUsable` 置为 true；导入页面只合并 `notes`，没有展示这些具体失败项。

依据：`ShitiAiClient.kt:204–218`、`:722–840`；`ImportScreen.kt:1325–1351`。

建议记录模型返回项数、有效项数、无效项序号和原因；部分成功应作为独立状态展示，不能只显示“请人工核对”的通用提示。原始题量是否齐全仍需与原文核对，不能拿模型自报数量作为证明。

### P1：修正兼容回退和连接诊断

1. Web 追问普通文本兜底前，`extractBalancedJsonV99` 已可能抛错，因此真正普通文本无法到达后面的兼容分支。已用内存 VM 复现。依据：`app.js:668–685`、`:8538–8552`。
2. Web 原文整理将除 AbortError 外的错误都视为结构化失败，再发文本清洗请求；401、429、网络错误或被包装成普通 Error 的超时也可能被重复请求。依据：`app.js:645–648`、`:927–938`。
3. Web 连接测试对 HTTP 200 的非完整响应校验较弱，`{}` 也可能被提示成功。应分开报告“网络可达”和“模型协议验证通过”。依据：`app.js:633–635`、`:650–659`。

### P1：先保护既有 CLOZE 和图片信息

- 双端 AI 核心五类题协议没有完整承载 `clozeItems`、每空选项/答案及共用材料。
- 原生 `questionsToJson` 未发送图片；Web 明确发送 `imagesSent=false`，并对单题图片结果降置信。

短期应明确拦截或保留原结构、提示能力不足，防止降格成普通填空。完整视觉支持可以后做，但题型信息保护不应等到“新功能阶段”。依据：原生 `ShitiAiClient.kt:491–528`、`AiPrompts.kt:103–145`；Web `app.js:565`、`:585`、`:8511–8513`。

## 6. 扩展架构建议：小步抽取现有边界

不建议重写客户端或先建立大型插件框架。可以沿现有统一请求入口，逐步形成下列职责：

| 边界 | 负责什么 | 优先复用 |
| --- | --- | --- |
| 传输 | 地址策略、鉴权、超时、取消、HTTP 错误、响应大小和终止原因 | 原生 AiEndpointPolicy/OkHttp；Web requestAiChatV99/AbortController |
| 任务协议 | 各任务的输入输出、题型完整性、schema 版本、业务校验 | 现有建议模型、structured-first 校验 |
| 任务执行 | 分批、进度、停止/继续、失败项、题目变更检查 | ImportScreen 批处理；Web 指纹和会话隔离；MinerU 取消思路 |
| 建议与采纳 | 差异预览、风险门禁、人工确认、撤销和来源 | 导入建议卡片、解析草稿、现有回滚 |
| 轻量记录 | 请求数、耗时、token usage、模型、任务状态 | 新增脱敏本地记录，不保存 Key 或默认记录题目全文 |

原生优先从长页面抽取独立 use case/任务状态管理；Web 可先把纯提示词和结果验证函数分离，保持纯前端分发和现有启动方式。两端先共享协议说明、JSON fixture 和验收用例；不必为了共享 Kotlin 与 JavaScript 的实现强行引入运行时桥接。

### 建议的最小结果协议

以下是设计建议，尚未实现：

```json
{
  "contractVersion": "1",
  "task": "generate_analysis",
  "results": [
    {
      "questionId": "existing-question-id",
      "status": "suggestion",
      "changes": { "analysis": "完整解析草稿" },
      "needsReview": true,
      "warnings": [],
      "evidence": []
    }
  ]
}
```

`evidence` 仅在提供材料检索/定位能力后承载可核查引用，空数组不代表有依据。请求 ID、输入摘要、模型和时间应由客户端生成/记录，不能由模型自行声明。

客户端还需验证：questionId 唯一且属于本批、字段白名单、题型枚举、选项 A–H、答案与选项对应、多空/完形位置与数量、内容长度、图片引用，以及题目是否在生成期间被编辑。未知字段或不符合任务权限的改动不得直接写入题库。

### 模型兼容与结构化输出

官方文档核实了一个关键区别：**JSON mode 主要约束输出为合法 JSON，仍需处理未完成响应；它不保证符合业务 schema，也不保证内容正确。** 支持严格结构化输出的服务也仍需处理拒绝、截断、接口错误和业务约束。

建议按实际探测或配置的能力分层：严格 schema → JSON mode → 纯文本兼容；兼容降级要告诉用户。不能因为接口声称 OpenAI-compatible，就假定它支持图像、严格 schema、流式或同一套参数。

保留当前 Chat Completions 主链即可，不必为增加上述能力统一迁移接口。Ollama 文档已说明兼容 API 的 `response_format` 支持；DeepSeek JSON 输出文档也要求合理设置输出 tokens，并提示异常空白/截断等边界。实际部署仍需用选定模型和服务版本验证。

官方依据，查阅日期为 2026-11-21：

- OpenAI：[Structured Outputs](https://platform.openai.com/docs/guides/structured-outputs)
- DeepSeek：[JSON Output](https://api-docs.deepseek.com/guides/json_mode)
- Ollama：[Structured Outputs](https://docs.ollama.com/capabilities/structured-outputs)、[OpenAI compatibility](https://docs.ollama.com/api/openai-compatibility)

### 费用与任务可靠性

- 先展示请求次数、耗时和服务返回的 input/output usage；价格由明确配置的模型单价计算，不内置未经核验的报价。
- 设置按任务区分的输出上限，发送前估算总上下文；估算不应显示成精确 token 数。
- 对 429/短暂 5xx 按服务约定做有上限的退避，401/403/参数错误直接提示；格式回退与网络重试分别计数，避免无限叠加。
- 原生将协程取消接入当前 OkHttp Call；“停止后续批次”和“取消当前请求”分别显示。客户端取消不承诺服务端已停止推理或计费。
- 追问采用最近轮次加摘要，保留用户可见原始对话；缓存键需包括题目内容摘要、模型、任务和提示词版本，改题后失效。
- 大批量任务再增加持久化队列/断点恢复；无需让完整任务数据库阻塞轻量用量展示。

## 7. 按价值排序的功能扩展

| 顺序 | 扩展 | 实现切入点 | 验收重点 |
| --- | --- | --- | --- |
| 1 | 已保存题库批量核对/补解析 | 复用现有批处理和建议模型，增加题库详情入口；默认仅缺解析/手选题 | 可停止/继续，修改过的题不写入，无关题不变，可撤销，不默默覆盖人工解析 |
| 2 | 知识点/难度/标签建议 | 复用现有 metadata；先由用户选择学科/允许标签，再生成建议 | 人工确认；与人工字段分清来源；跨端导出导入不丢失 |
| 3 | 错因复盘、分层提示 | 单题上下文加用户答案、参考答案、最近练习记录；单独结果字段 | 错因可编辑；提示分级且按需揭晓；不能把模型猜测当作学生真实思路 |
| 4 | 完形填空完整 AI 支持 | 子题 ID、每空选项/答案/解析、共用材料结构贯穿输入输出 | 子题不丢、不串空，A–H 和选项打乱映射正确；前期先完成能力拦截 |
| 5 | 图片题 AI 分析 | 题图资产 → 缩放/数量限制 → 用户确认发送 → vision-capable 模型 | 实际图片确已发送；缺图不能声称读图；数学图表/模糊扫描分别评测 |
| 6 | 相似题/变式题 | 复用当前题干与知识点，生成结果进入导入预览，独立新 ID | 原题不变；不直接进入正式题库；检验答案自洽、重复率、题意和单位 |
| 7 | 简答题分项评价 | 用户提供/确认评分要点，模型给分项依据与建议 | 与规则判分分开；不默认改变考试成绩或错题记录；人工可推翻 |
| 8 | 教材依据问答/RAG | 材料导入、分块、页码/段落定位 → 本地检索 → 携证据解答 | 能跳回原文；未检索到依据应明确说明；引用正确性单独评测 |

顺序不表示严格串行。知识点和错因功能可先支持文字题，不必等待视觉模型上线；图片题和材料检索需要独立的数据、隐私与质量验证。

RAG 初期可先用章节、关键词和现有题目搜索缩小范围，再判断是否需要 embedding/向量索引。当前未发现完整的分块、向量检索和引用定位链路，不建议先上向量数据库再寻找使用场景。

不建议现阶段优先建设：自由漫聊页、全自动无审核批量出题、AI 自动改正式考试成绩、跨应用自主 Agent 或强制云端托管题库。这些与当前题库导入/刷题主线的收益比尚未证明。

## 8. 推荐实施阶段与完成条件

### 阶段 A：可靠性收口

修复第 5 节确认问题；补齐 CLOZE/图片能力保护、风险门禁、部分成功展示、错误分类。

完成条件：当前单题 AI 25 项回归全部通过；新增风险拒绝、普通文本追问、混合有效无效题、取消/超时等测试；保存解析时题目其他字段和无关题完整不变。当前问题均未在本次研究中修改。

另需验证原文整理运行中清空预览、重新识别、切换导入来源后的旧响应隔离。现有 requestId/owner 隔离主要在单题会话中较完整；原文整理存在失败后恢复旧快照的代码路径，本次未进行该竞态的端到端复现，不能将其列作已确认缺陷。

### 阶段 B：已有能力复用

原生优先增加存量题库核对/补解析，抽出任务编排，接入取消和轻量 usage；Web 同步关键协议及测试。

完成条件：大批次中断能说明已处理/未处理数量；被编辑或删除的题不会接受旧结果；用户能看到差异、模型来源并撤销；失败不会使已确认数据丢失。

### 阶段 C：学习闭环与完整题型

知识点建议、错因复盘、分层提示，以及 CLOZE 完整请求/结果协议；再按真实需求加入视觉分析、变式题、主观题分项评价。

完成条件：每项都有人工审核样本，按题型和失败类型分别统计；AI 输出与正式答案、考试成绩、复习调度之间的权限边界可验证。

### 阶段 D：材料检索与依据

在用户确有教材/资料问答需求时补分块、定位和检索，再决定是否引入向量化。

完成条件：引用可以定位原文，材料不足时不编造依据；检索命中率与模型作答质量分别评测。

## 9. 本次验证记录

本节只记录本次实际验证；既有文档中的历史测试总数不作为本次结果。

| 验证 | 结果与限制 |
| --- | --- |
| Web 本地/内网 AI 网络策略单测 | `node apps/web/tests/ai-local-network.test.cjs` 通过；为本地测试，不能证明真实浏览器 CORS/服务配置均可用 |
| Web AI 测试框架自检 | 通过；本地静态服务与 mock AI 响应，无真实服务调用 |
| Web 单题 AI E2E 当前工作区 | 25 项：16 通过、9 失败，集中在第 5 节保存链回归 |
| Web 保存链对照实验 | 仅内存响应换回 HEAD 的 saveSilent 后 25/25 通过；未修改源码，不算修复或当前工作区通过 |
| Web 风险采纳与普通文本追问 | 内存 VM 两项最小复现确认问题；未改源码 |
| Android 原生定向 AI/密钥测试 | Gradle 定向 5 类均初始化 ClassNotFoundException；绕过 worker、使用相同 classpath 运行 JUnitCore：发现 25 项，7 项端点策略通过，18 项因本次离线查找路径未找到所需 Robolectric Android 运行时而未进入业务断言 |
| 外部模型、真机、真实费用 | 未验证；不将 mock 正常响应等同于模型准确率或设备验收 |

Web 本次执行命令，工作目录为仓库根目录：

```powershell
node apps/web/tests/ai-local-network.test.cjs

$env:NODE_PATH='C:\Users\30458\.cache\codex-runtimes\codex-primary-runtime\dependencies\node\node_modules'
node test/web-ai-practice/runner.cjs --self-test `
  --executable-path 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
node test/web-ai-practice/runner.cjs `
  --executable-path 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
```

原生本次 Gradle 命令，工作目录为 `apps/android`：

```powershell
$env:JAVA_HOME='C:\Users\30458\.jdks\temurin21\jdk-21.0.12.1+1'
$env:ANDROID_HOME='D:\Android\SDK'
.\gradlew.bat :app:testNativeDebugUnitTest --offline `
  --tests 'com.shiti.quiz.ai.*' `
  --tests 'com.shiti.quiz.security.AiApiKeyStoreTest' `
  --tests 'com.shiti.quiz.security.RepositoryAiKeyTest' `
  --console=plain
```

之后直接复用该构建生成的 classpath，对同样 5 类进行诊断。以下 classpath 临时文件名仅对应本次执行，重新运行 Gradle 后可能改变：

```powershell
$classpathLines=Get-Content -LiteralPath `
  'C:\Users\30458\.gradle\.tmp\gradle-worker-classpath3281406538706187493txt' `
  -Encoding UTF8
$testClasspath=$classpathLines[1].Replace('\\','\')
& "$env:JAVA_HOME\bin\java.exe" `
  '-Dfile.encoding=UTF-8' '-Drobolectric.offline=true' `
  '-cp' $testClasspath org.junit.runner.JUnitCore `
  com.shiti.quiz.ai.AiEndpointPolicyTest `
  com.shiti.quiz.ai.ShitiAiClientLocalTest `
  com.shiti.quiz.ai.ShitiAiImportPathsTest `
  com.shiti.quiz.security.AiApiKeyStoreTest `
  com.shiti.quiz.security.RepositoryAiKeyTest
```

JUnitCore 离线解析在其查找路径未找到 `android-all-instrumented-9-robolectric-4913185-2-i6.jar`；本次未穷举本机/缓存是否另有该文件，也没有下载依赖或修改构建配置。这是绕过 worker 的诊断执行，不替代 Gradle 完整测试流程。Gradle worker 类加载错误的具体根因尚未确定，不应直接归因为中文路径或编码。

Web 结果只输出至 stdout JSONL，未使用 `--report` 保存，也无截图。原生 HTML 报告 `apps/android/app/build/reports/tests/testNativeDebugUnitTest/index.html` 仅对应 5 个 Gradle 初始化错误，不包含后续 JUnitCore 的 25 项诊断结果。

后续应建立固定、去隐私的评测集，覆盖客观题、多空、CLOZE、简答、公式、图表、缺答案、错答案、截断、重复 ID、题量变化与提示注入样本。程序回归验证结构与副作用；模型评测另行统计答案正确、题意保真、引用可核查和人工采纳情况，二者不能互相替代。

## 10. 文档与版本注意事项

- 当前构建配置中的原生版本为 `0.9.17.2`，见 `apps/android/app/build.gradle.kts:32`；`docs/README.md` 中仍出现旧版本与历史测试数量。本次未把这些旧数量当作现状。
- `docs/universal/架构说明.md` 中的 `packages/core/parser/types` 是后续规划，当前并未落地对应共享目录；“共享规则”不能解释成两端共用同一份 AI/解析器运行代码。
- 工作区正进行包名、品牌和其他功能迁移。报告以 `com/shiti/quiz` 及当前文件为准，不对已有未提交改动做回退、提交或发布。

## 11. 关键源码与测试速查

下列路径相对仓库根目录，行号对应研究时的工作区，后续代码变更可能移动。

| 文件 | 主要定位 |
| --- | --- |
| `apps/android/app/src/native/java/com/shiti/quiz/ai/ShitiAiClient.kt` | :90–397 任务 API；:400–455 请求；:491–528 题目序列化；:589–840 结果与结构校验 |
| `apps/android/app/src/native/java/com/shiti/quiz/ai/AiPrompts.kt` | 任务提示词、题型与图片信息约束 |
| `apps/android/app/src/native/java/com/shiti/quiz/ai/AiEndpointPolicy.kt` | :13–75 端点及连接策略 |
| `apps/android/app/src/native/java/com/shiti/quiz/ui/screens/ImportScreen.kt` | :338–610 批处理；:1280–1374 识别；:1556–1644 整理；:4678–4696 补答案约束 |
| `apps/android/app/src/native/java/com/shiti/quiz/ui/screens/PracticeScreen.kt` | :734–811 临时参考；:918–1072 单题、追问和保存 |
| `apps/android/app/src/native/java/com/shiti/quiz/ui/components/AiAnalysisFillPanel.kt` | :39–131 编辑器补解析 |
| `apps/android/app/src/native/java/com/shiti/quiz/state/QuizRepository.kt` | :631–641 配置；:1414–1471 回写；:2221–2312 临时判定；:6376–6386 元数据持久化 |
| `apps/android/app/src/native/java/com/shiti/quiz/importer/model/ImportModels.kt` | :5–29 Question 已有扩展字段 |
| `apps/android/app/src/native/java/com/shiti/quiz/document/DocumentRecognitionManager.kt` | :304–313 识别任务取消；:393–437 进入导入草稿 |
| `apps/android/app/src/native/java/com/shiti/quiz/security/AiApiKeyStore.kt` | AI 配置与加密密钥关联存储 |
| `apps/android/app/src/native/java/com/shiti/quiz/security/SecureSecretStore.kt` | :18–118 Keystore/AES-GCM 与迁移 |
| `apps/web/app.js` | :226–238 保存链；:250–450 配置/网络；:564–960 导入 AI；:8477–8693 单题 AI |
| `apps/web/tests/ai-local-network.test.cjs` | 本地网络策略及兼容请求测试 |
| `test/web-ai-practice/README.md` | 浏览器单题 AI 回归运行说明 |
| `test/web-ai-practice/cases.cjs` | 生成/追问/会话隔离/保存/回滚等回归 |
| `apps/android/app/src/testNative/java/com/shiti/quiz/ai/` | 端点、客户端、本地兼容接口及导入路径测试 |
| `apps/android/app/src/testNative/java/com/shiti/quiz/security/` | 密钥迁移、配置一致性和清理测试 |
