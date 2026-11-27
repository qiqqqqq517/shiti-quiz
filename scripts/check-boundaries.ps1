$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$script:violations = [System.Collections.Generic.List[string]]::new()

function Assert-NoMatch($relativePath, $pattern, $message) {
    $full = Join-Path $root $relativePath
    if ((Test-Path -LiteralPath $full) -and (Select-String -LiteralPath $full -Pattern $pattern -Quiet)) {
        $script:violations.Add($message)
    }
}

function Assert-Match($relativePath, $pattern, $message) {
    $full = Join-Path $root $relativePath
    if (-not (Test-Path -LiteralPath $full) -or -not (Select-String -LiteralPath $full -Pattern $pattern -Quiet)) {
        $script:violations.Add($message)
    }
}

# --- 模块依赖方向 ---
Assert-NoMatch 'apps/android/shared/core/build.gradle.kts' 'pdfbox|kxml' 'core 不得依赖文件解析库'
Assert-NoMatch 'apps/android/shared/core/build.gradle.kts' 'project\(":shared:' 'core 不得依赖其他 shared 模块'
Assert-NoMatch 'apps/android/shared/application/build.gradle.kts' 'sqldelight|shared:data' 'application 不得依赖 data 或 SQLDelight'
Assert-Match 'apps/android/shared/data/build.gradle.kts' 'shared:application' 'data 应实现 application 的端口'
Assert-Match 'apps/android/shared/importer/build.gradle.kts' 'shared:core' 'importer 应依赖 core 的领域模型'

# --- 约定插件与版本目录 ---
$kmpModules = @('shared/core', 'shared/data', 'shared/ai', 'shared/cloud', 'shared/application', 'shared/importer', 'composeApp')
foreach ($module in $kmpModules) {
    $buildFile = "apps/android/$module/build.gradle.kts"
    if (-not (Test-Path -LiteralPath (Join-Path $root $buildFile))) { continue }
    Assert-Match $buildFile 'shiti\.kmp\.library' "$module 应使用 shiti.kmp.library 约定插件"
    Assert-NoMatch $buildFile 'androidTarget\(\)|jvm\("desktop"\)|compileSdk\s*=' "$module 不应再手写 KMP/Android 公共配置"
}

# --- 硬编码第三方坐标（只拦带版本号的 group:artifact:version） ---
$allBuildFiles = Get-ChildItem -Recurse -Filter build.gradle.kts (Join-Path $root 'apps/android') -File |
    Where-Object { $_.FullName -notmatch '\\build\\' }
foreach ($build in $allBuildFiles) {
    if (Select-String -LiteralPath $build.FullName -Pattern '"[a-zA-Z0-9.\-]+:[a-zA-Z0-9.\-]+:[0-9][^"]*"' -Quiet) {
        $script:violations.Add("$($build.FullName.Replace($root + [System.IO.Path]::DirectorySeparatorChar, '')) 含硬编码第三方坐标，请改用 libs.xxx")
    }
}

# --- 页面不得直接持有数据库 ---
$uiRoot = Join-Path $root 'apps/android/app/src/native/java/com/shiti/quiz/ui'
if (Test-Path -LiteralPath $uiRoot) {
    Get-ChildItem -Recurse -Filter *.kt $uiRoot | ForEach-Object {
        if (Select-String -LiteralPath $_.FullName -Pattern 'import com\.shiti\.quiz\.data\.QuizDatabase' -Quiet) {
            $script:violations.Add("$($_.FullName.Replace($root + [System.IO.Path]::DirectorySeparatorChar, '')) 直接引用 QuizDatabase")
        }
    }
}

# --- 新增文件体量（存量不追溯） ---
$baseRef = if (git -C $root rev-parse --verify --quiet origin/main) { 'origin/main' } else { 'HEAD~1' }
$addedFiles = git -C $root diff --name-only --diff-filter=A "$baseRef...HEAD" -- '*.kt' 2>$null
foreach ($rel in $addedFiles) {
    $full = Join-Path $root $rel
    if ((Test-Path -LiteralPath $full) -and ((Get-Content -LiteralPath $full).Count -gt 400)) {
        $script:violations.Add("$rel 超过 400 行，请按职责拆分")
    }
}

if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项边界违规"
}
Write-Host '边界检查通过'
