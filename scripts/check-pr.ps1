param(
    [string]$Title = $env:PR_TITLE,
    [string]$BaseRef = 'origin/main'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$script:violations = [System.Collections.Generic.List[string]]::new()

if ($Title -and $Title -notmatch '^(feat|fix|refactor|test|docs|build|ci|chore|release)(\([\w.\-]+\))?!?: .+') {
    $script:violations.Add("PR 标题不符合约定：'$Title'")
}

# 禁止提交的文件类型
$added = git -C $root diff --name-only --diff-filter=A "$BaseRef...HEAD" 2>$null
foreach ($file in $added) {
    if ($file -match '\.(apk|exe|msi|db|sqlite|jks|keystore|p12|pem|key)$' -or
        $file -match '(^|/)(secrets|credentials)[^/]*\.(json|properties|txt|xml)$') {
        $script:violations.Add("不应提交的文件：$file")
    }
}

# 二进制数据库只允许出现在 sqldelight/databases/ 下
foreach ($file in $added) {
    if ($file -match '\.db$' -and $file -notmatch 'sqldelight/databases/') {
        $script:violations.Add("数据库文件只能放在 sqldelight/databases/：$file")
    }
}

if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项违规"
}
Write-Host 'PR 检查通过'
