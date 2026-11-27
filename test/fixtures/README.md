# 测试目录说明

| 目录 | 用途 | 是否在 CI 运行 |
| --- | --- | --- |
| `native-parser-regression/` | 外部解析器回归：`samples/` 输入、`expected/` 期望、`runner/` 独立 Gradle 工程、`tools/compare_regression.py` 比对 | 是，73 例 |
| `android-katex/` | KaTeX 公式渲染的离线资源与用例 | 是，`LatexComparisonBankTest` |
| `web-session/`、`web-webdav/`、`web-ai-practice/` | **历史 Web 版**的会话、WebDAV、AI 练习测试 | 否。仅作旧 JSON/ZIP 格式参考 |
| `fixtures/` | 跨模块共用的测试素材（题库样本、带图 ZIP、旧格式备份） | 被上面各目录引用 |

新增共用的题库样本放 `fixtures/`，不要放进某个模块的测试资源目录。

专有题库、含个人信息的文件、真实密钥**不得**进入本目录。
