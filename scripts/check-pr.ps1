param(
    [string]$Title = $env:PR_TITLE,
    [string]$BaseRef = 'origin/main'
)
$ErrorActionPreference = 'Stop'
if (-not $PSBoundParameters.ContainsKey('BaseRef') -and $env:SHITI_BASE_REF) { $BaseRef = $env:SHITI_BASE_REF }
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'changed-files.ps1')
$base = Resolve-PlanBase $root $BaseRef
$violations = [Collections.Generic.List[string]]::new()

if ($env:GITHUB_EVENT_NAME -eq 'pull_request' -and [string]::IsNullOrWhiteSpace($Title)) { $violations.Add('PR 事件缺少标题。') }
if ($Title -and $Title -notmatch '\A(feat|fix|refactor|test|docs|build|ci|chore|release)(\([\w.-]+\))?!?: \S(?:[^\r\n]*\S)?\z') {
    $violations.Add('PR 标题不符合 类型(范围): 说明 约定。')
}

# Existing historical artifacts are retained. New paths (including renames) are rejected.
$changed = @(Get-PlanChangedFiles $root $base)
foreach ($path in $changed) {
    if ($path -match '\.(apk|exe|msi|db|sqlite|sqlite3|jks|keystore|p12|pfx|pem|key)$' -or
        $path -match '(^|/)(secrets|credentials)[^/]*\.(json|properties|txt|xml)$') {
        if (-not (Get-PlanBlobId $root $base $path)) { $violations.Add("不应新增或改名引入的产物、数据库或凭证：$path") }
    }
}

# Protect both the worktree and index against the immutable legacy schema snapshot.
$snapshot = 'apps/android/shared/data/src/commonMain/sqldelight/databases/1.db'
$expected = Get-PlanBlobId $root $base $snapshot
if (-not $expected) { throw '比较基线缺少旧 1.db 基线快照，停止文件卫生门禁。' }
if (-not (Test-Path -LiteralPath (Join-Path $root $snapshot) -PathType Leaf)) {
    $violations.Add('旧 1.db 基线快照缺失或被移动。')
} else {
    $actual = (Invoke-PlanGit $root @('hash-object', "--path=$snapshot", '--', $snapshot)).Trim()
    if ($actual -cne $expected) { $violations.Add('旧 1.db 基线快照被修改。') }
}
$indexHash = Get-PlanBlobId $root ':' $snapshot
if (-not $indexHash) { $violations.Add('暂存候选删除了旧 1.db 基线快照。') }
elseif ($indexHash -cne $expected) { $violations.Add('暂存候选修改了旧 1.db 基线快照。') }

if ($violations.Count) {
    $violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($violations.Count) 项文件卫生违规"
}
Write-Host 'PR 文件卫生检查通过'
