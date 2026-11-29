# Web short-answer AI save progress TDD evidence

Base: 84d5e45944b22dd38ecfe35fb0a03307da529754. Branch: fix-web-short-analysis-progress. All changes and runs use the isolated worktree.

## User guarantees

Normal short-answer reveal creates and persists practice progress. Saving an AI analysis refreshes the unscored short-answer feedback and retains its self-assessment controls without changing progress, including updatedAt, answers, counters, records, or position.

## RED

The parent supplied a valid 24 passed / 1 failed run at ../../.reports/drafts/external-acceptance-20261129/web-ai-existing-driver/business.stdout.jsonl in the frozen parent checkout. Its failing case is short-answer-reveal-path-unaffected-by-ai.

The same existing case now also asserts that normal reveal creates a timestamped progress entry and persists it to localStorage. Before changing production code, the isolated worktree reran this stronger case using the existing Playwright Core 1.65.1 import adapter and installed Edge. It failed at the unchanged assertOnlyAnalysis comparison: progress updatedAt changed from 2026-11-29T04:41:23.785Z to 2026-11-29T04:41:23.868Z. New normal-reveal assertions passed before that point.

Command (Node is the installed runtime executable):

```powershell
& 'C:/Users/30458/.dsh/dsh-runtimes/dsh-next-primary-runtime/dependencies/node/bin/node.exe' -r './.reports/drafts/external-acceptance-20261129/web-ai-existing-driver/existing-playwright.cjs' './test/web-ai-practice/runner.cjs' --executable-path 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' --timeout 15000 --filter 'short-answer-reveal-path-unaffected-by-ai'
```

Raw evidence: [.stdout](../../.reports/drafts/web-short-analysis-progress-20261129/red-single.stdout.jsonl), [.stderr](../../.reports/drafts/web-short-analysis-progress-20261129/red-single.stderr.log). Summary: 0 passed / 1 failed / exitCode 1. Started 2026-11-29T04:41:21.7483446Z; ended 2026-11-29T04:41:24.2147563Z. webRoot and originalHarness point into this worktree.

## Implementation and GREEN

Not implemented or verified at this RED checkpoint. No timestamp exemptions were added to the harness.

## Scope

Synthetic fixtures, fake keys, loopback static service and routed mock AI only. No package installation, real-account requests, Gradle, parent product/artifact edits, push or merge. The copied adapter's productOrTestFilesChanged=false field describes its import adaptation only; this task intentionally adds the test assertion above. Coverage percentage is not measured by this E2E runner and is not claimed.
