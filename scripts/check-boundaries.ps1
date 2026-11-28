param([string]$BaseRef = 'origin/main')
$ErrorActionPreference = 'Stop'
if (-not $PSBoundParameters.ContainsKey('BaseRef') -and $env:SHITI_BASE_REF) { $BaseRef = $env:SHITI_BASE_REF }
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'changed-files.ps1')
$base = Resolve-PlanBase $root $BaseRef
$violations = [Collections.Generic.List[string]]::new()
$changed = @(Get-PlanChangedFiles $root $base)
$added = @(Get-PlanChangedFiles $root $base -AddedOnly)
$staged = @(Get-PlanDiffRecords $root $base -Cached)

function Assert-Build([string]$Path, [string]$Required = '', [string]$Forbidden = '') {
    if (-not (Test-Path -LiteralPath (Join-Path $root $Path) -PathType Leaf)) { $violations.Add("缺少构建文件：$Path [工作树]") }
    foreach ($record in $staged) {
        if (($record.Path -ceq $Path -and $record.Status -eq 'D') -or $record.OldPath -ceq $Path) {
            $violations.Add("缺少构建文件：$Path [暂存]")
        }
    }
    foreach ($version in @(Get-PlanFileVersions $root $Path)) {
        if ($Required -and $version.Text -notmatch $Required) { $violations.Add("$Path [$($version.Source)] 缺少 $Required") }
        if ($Forbidden -and $version.Text -match $Forbidden) { $violations.Add("$Path [$($version.Source)] 违反 $Forbidden") }
    }
}

# Preserve the existing core/importer rules; the application pilot adds its own direction.
Assert-Build 'apps/android/shared/core/build.gradle.kts' '' 'pdfbox|kxml|project\(\s*":(?:shared:|app"|composeApp"|desktopApp")'
Assert-Build 'apps/android/shared/application/build.gradle.kts' '' 'sqldelight|shared:data'
Assert-Build 'apps/android/shared/data/build.gradle.kts' 'project\(\s*":shared:application"\s*\)' ''
Assert-Build 'apps/android/shared/importer/build.gradle.kts' 'project\(\s*":shared:core"\s*\)' ''
# AI/cloud consume pure asset contracts from core, never the document parser module.
foreach ($service in @('ai', 'cloud')) {
    Assert-Build "apps/android/shared/$service/build.gradle.kts" '' 'project\(\s*":shared:importer"\s*\)'
}
$kmpModules = @('shared/core', 'shared/data', 'shared/ai', 'shared/cloud', 'shared/application', 'shared/importer', 'composeApp')
foreach ($module in $kmpModules) {
    Assert-Build "apps/android/$module/build.gradle.kts" 'shiti\.kmp\.library' 'androidTarget\(\)|jvm\("desktop"\)|compileSdk\s*='
}

# Git inventory includes staged-only files without traversing ignored build/cache directories.
$rawInventory = Invoke-PlanGit $root @('ls-files', '--cached', '--others', '--exclude-standard', '-z')
$inventory = @($rawInventory.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries) | Sort-Object -Unique -CaseSensitive)
$coordinate = '"[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+:[0-9][^"]*"'
$buildFiles = @($inventory + $changed | Where-Object {
    $_ -match '^(?:apps/android|buildLogic)/(?:.*/)?build\.gradle\.kts$' -and
    $_ -notmatch '(^|/)(build|\.gradle|\.gradle-project-cache)/'
} | Sort-Object -Unique -CaseSensitive)
foreach ($path in $buildFiles) {
    foreach ($version in @(Get-PlanFileVersions $root $path)) {
        if ($version.Text -match $coordinate) { $violations.Add("$path [$($version.Source)] 含硬编码第三方版本坐标") }
    }
}

$applicationFiles = @($inventory + $changed | Where-Object { $_ -match '^apps/android/shared/application/src/.+\.kt$' } | Sort-Object -Unique -CaseSensitive)
foreach ($path in $applicationFiles) {
    foreach ($version in @(Get-PlanFileVersions $root $path)) {
        if ($version.Text -match '(?m)^\s*import\s+(com\.shiti\.quiz\.data(?:\.|$)|app\.cash\.sqldelight(?:\.|$))') {
            $violations.Add("$path [$($version.Source)] 的 application 导入数据实现或 SQLDelight")
        }
    }
}

# Only direct-dependency growth is forbidden on legacy UI pages, per file and symbol.
$symbols = @('QuizDatabase', 'QuestionBankStore', 'StudyStore', 'CanonicalStateStore', 'SqlStudyRepository', 'SqlStudyQueries', 'DatabaseFactory', 'AndroidQuizStorage', 'AndroidDatabaseDriverFactory', 'DesktopDatabaseDriverFactory')
$uiPattern = '^apps/android/(app/src/native/java/com/shiti/quiz/ui/|composeApp/src/(jvmAndAndroidMain|androidMain|desktopMain)/)'
foreach ($path in @($changed | Where-Object { $_ -match $uiPattern -and $_ -match '\.kt$' })) {
    if ($path -ceq 'apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt') { continue }
    $hash = Get-PlanBlobId $root $base $path
    $oldText = if ($hash) { Invoke-PlanGit $root @('cat-file', 'blob', $hash) } else { '' }
    foreach ($version in @(Get-PlanFileVersions $root $path)) {
        foreach ($symbol in $symbols) {
            $pattern = '\b' + [regex]::Escape($symbol) + '\b'
            if ([regex]::Matches($version.Text, $pattern).Count -gt [regex]::Matches($oldText, $pattern).Count) {
                $violations.Add("$path [$($version.Source)] 增加 $symbol 直接依赖，请改传应用端口")
            }
        }
        $sqlPattern = 'app\.cash\.sqldelight\b|com\.shiti\.quiz\.data\.\*'
        if ([regex]::Matches($version.Text, $sqlPattern).Count -gt [regex]::Matches($oldText, $sqlPattern).Count) {
            $violations.Add("$path [$($version.Source)] 新增 SQLDelight/数据实现通配导入")
        }
    }
}
foreach ($path in @($added | Where-Object { $_ -match '\.kt$' })) {
    foreach ($version in @(Get-PlanFileVersions $root $path)) {
        if ($version.LineCount -gt 400) { $violations.Add("$path [$($version.Source)] 超过 400 行，请按职责拆分") }
    }
}
if ($violations.Count) {
    $violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($violations.Count) 项边界违规"
}
Write-Host '边界检查通过'
