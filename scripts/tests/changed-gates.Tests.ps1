[CmdletBinding()]
param(
    [string[]]$Case = @(),
    [string]$ReportPath,
    [string]$ScriptsRoot = (Split-Path -Parent $PSScriptRoot)
)
$ErrorActionPreference = 'Stop'
# Plain PowerShell integration runner: no Pester install, Gradle or network required.
$fixtureRoot = Join-Path ([IO.Path]::GetTempPath()) ('shiti-changed-gates-' + [guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($fixtureRoot)
$script:results = [Collections.Generic.List[object]]::new()
$script:invocations = [Collections.Generic.List[object]]::new()
$script:activeCase = ''
$script:sourceHashes = @{}
$snapshot = 'apps/android/shared/data/src/commonMain/sqldelight/databases/1.db'
$ui = 'apps/android/app/src/native/java/com/shiti/quiz/ui/Legacy.kt'
$composeUi = 'apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/screens/Page.kt'
$composition = 'apps/android/composeApp/src/jvmAndAndroidMain/kotlin/com/shiti/quiz/compose/App.kt'
$coreBuild = 'apps/android/shared/core/build.gradle.kts'
$appBuild = 'apps/android/shared/application/build.gradle.kts'
$dataBuild = 'apps/android/shared/data/build.gradle.kts'
$importerBuild = 'apps/android/shared/importer/build.gradle.kts'

function Invoke-Process([string]$Executable, [string[]]$Arguments, [string]$Directory, [hashtable]$Environment = @{}) {
    $info = [Diagnostics.ProcessStartInfo]::new()
    $info.FileName = $Executable
    $info.WorkingDirectory = $Directory
    $info.UseShellExecute = $false
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $info.StandardOutputEncoding = [Text.UTF8Encoding]::new($false)
    $info.StandardErrorEncoding = [Text.UTF8Encoding]::new($false)
    foreach ($argument in $Arguments) { [void]$info.ArgumentList.Add($argument) }
    foreach ($key in @('SHITI_BASE_REF', 'PR_TITLE', 'GITHUB_EVENT_NAME', 'GIT_DIR', 'GIT_WORK_TREE', 'GIT_INDEX_FILE', 'GIT_OBJECT_DIRECTORY', 'GIT_ALTERNATE_OBJECT_DIRECTORIES')) {
        [void]$info.Environment.Remove($key)
    }
    foreach ($entry in $Environment.GetEnumerator()) { $info.Environment[$entry.Key] = [string]$entry.Value }
    $process = [Diagnostics.Process]::Start($info)
    $outTask = $process.StandardOutput.ReadToEndAsync()
    $errTask = $process.StandardError.ReadToEndAsync()
    $process.WaitForExit()
    $result = [pscustomobject]@{ Code = $process.ExitCode; Out = $outTask.GetAwaiter().GetResult(); Err = $errTask.GetAwaiter().GetResult() }
    $process.Dispose()
    return $result
}
function Git([string]$Root, [string[]]$Arguments) {
    $result = Invoke-Process (Get-Command git -CommandType Application | Select-Object -First 1).Source (@('-C', $Root) + $Arguments) $Root
    if ($result.Code) { throw "fixture git $($Arguments -join ' ') failed: $($result.Err)" }
    return $result.Out.TrimEnd("`r", "`n")
}
function Put([string]$Root, [string]$Path, [string]$Text) {
    $full = [IO.Path]::GetFullPath((Join-Path $Root $Path))
    if (-not $full.StartsWith($fixtureRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { throw 'Refusing write outside fixture root.' }
    [void][IO.Directory]::CreateDirectory((Split-Path -Parent $full))
    [IO.File]::WriteAllText($full, $Text, [Text.UTF8Encoding]::new($false))
}
function Delete-FixtureFile([string]$Root, [string]$Path) {
    $full = [IO.Path]::GetFullPath((Join-Path $Root $Path))
    if (-not $full.StartsWith($fixtureRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { throw 'Refusing delete outside fixture root.' }
    [IO.File]::Delete($full)
}
function Snapshot([string]$Root) {
    # Includes all tracked/untracked bytes and exact index bytes; Git read-only commands must not refresh it.
    $files = [Collections.Generic.List[string]]::new()
    foreach ($file in [IO.Directory]::EnumerateFiles($Root, '*', [IO.SearchOption]::AllDirectories)) {
        $relative = [IO.Path]::GetRelativePath($Root, $file).Replace('\', '/')
        if ($relative.StartsWith('.git/')) { continue }
        $files.Add($relative + ':' + (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash)
    }
    return (@($files | Sort-Object) + @('INDEX:' + (Get-FileHash -LiteralPath (Join-Path $Root '.git/index') -Algorithm SHA256).Hash)) -join "`n"
}
function Gate([string]$Root, [string]$Name, [string[]]$Arguments = @(), [hashtable]$Environment = @{}) {
    $before = Snapshot $Root
    $result = Invoke-Process (Join-Path $PSHOME 'pwsh') (@('-NoLogo', '-NoProfile', '-File', (Join-Path $Root "scripts/$Name.ps1")) + $Arguments) $Root $Environment
    $script:invocations.Add([pscustomobject]@{ Case = $script:activeCase; Gate = $Name; ExitCode = $result.Code; StdoutLength = $result.Out.Length; StderrLength = $result.Err.Length })
    $after = Snapshot $Root
    if ($after -cne $before) { throw "$Name changed fixture content or index: $(@(Compare-Object ($before -split "`n") ($after -split "`n")) | Out-String)" }
    return $result
}
function Expect([bool]$Condition, [string]$Message) { if (-not $Condition) { throw $Message } }
function Expect-Gate($Result, [bool]$Pass, [string]$Pattern = '') {
    Expect (($Result.Code -eq 0) -eq $Pass) "expected pass=$Pass, exit=$($Result.Code); $($Result.Out) $($Result.Err)"
    if ($Pattern) { Expect (($Result.Out + $Result.Err) -match $Pattern) "missing diagnostic $Pattern; $($Result.Out) $($Result.Err)" }
}
function Probe([string]$Root, [string]$Base, [string]$Mode = 'Changed') {
    $result = Gate $Root 'probe-changed' @('-BaseRef', $Base, '-Mode', $Mode)
    Expect-Gate $result $true
    return @(ConvertFrom-Json $result.Out)
}
function Run-Case([string]$Name, [scriptblock]$Body) {
    if ($Case.Count -and $Name -notin $Case) { return }
    $script:activeCase = $Name
    $root = Join-Path $fixtureRoot $Name
    [void][IO.Directory]::CreateDirectory($root)
    # Enumerate immediate seed entries, including .git.
    foreach ($entry in Get-ChildItem -LiteralPath (Join-Path $fixtureRoot 'seed') -Force) { Copy-Item -LiteralPath $entry.FullName -Destination $root -Recurse -Force }
    try {
        foreach ($scriptName in @('changed-files', 'check-boundaries', 'check-pr')) {
            $source = Join-Path $ScriptsRoot "$scriptName.ps1"
            if (Test-Path -LiteralPath $source) {
                Expect ((Get-FileHash -LiteralPath $source).Hash -eq (Get-FileHash -LiteralPath (Join-Path $root "scripts/$scriptName.ps1")).Hash) "fixture script differs: $scriptName"
            }
        }
        & $Body $root
        $script:results.Add([pscustomobject]@{ Case = $Name; Passed = $true; Detail = '' })
        Write-Host "PASS $Name"
    } catch {
        $script:results.Add([pscustomobject]@{ Case = $Name; Passed = $false; Detail = $_.Exception.Message })
        Write-Host "FAIL $Name`: $($_.Exception.Message)"
    }
}

$seed = Join-Path $fixtureRoot 'seed'
[void][IO.Directory]::CreateDirectory((Join-Path $seed 'scripts'))
foreach ($name in @('changed-files', 'check-boundaries', 'check-pr')) {
    $source = Join-Path $ScriptsRoot "$name.ps1"
    if (Test-Path -LiteralPath $source) {
        $script:sourceHashes["$name.ps1"] = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash
        Copy-Item -LiteralPath $source -Destination (Join-Path $seed "scripts/$name.ps1")
    }
}
Put $seed 'scripts/probe-changed.ps1' @'
param([string]$BaseRef, [ValidateSet('Changed', 'Added', 'Base')][string]$Mode = 'Changed')
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'changed-files.ps1')
$root = Split-Path -Parent $PSScriptRoot
if ($Mode -eq 'Base') { ConvertTo-Json -InputObject @(Resolve-PlanBase $root $BaseRef) -Compress }
else { ConvertTo-Json -InputObject @(Get-PlanChangedFiles $root $BaseRef -AddedOnly:($Mode -eq 'Added')) -Compress }
'@
foreach ($module in @('shared/core', 'shared/application', 'shared/data', 'shared/importer', 'shared/ai', 'shared/cloud', 'composeApp')) {
    $text = "plugins { id(`"shiti.kmp.library`") }`n"
    if ($module -eq 'shared/data') { $text += 'dependencies { implementation(project(":shared:application")) }' + "`n" }
    if ($module -eq 'shared/importer') { $text += 'dependencies { api(project(":shared:core")) }' + "`n" }
    Put $seed "apps/android/$module/build.gradle.kts" $text
}
Put $seed 'apps/android/desktopApp/build.gradle.kts' 'plugins { kotlin("jvm") }'
Put $seed 'apps/android/shared/application/src/commonMain/kotlin/Port.kt' 'interface Port'
Put $seed $ui "import com.shiti.quiz.data.QuizDatabase`nclass Legacy(val db: QuizDatabase)`n"
Put $seed $composeUi "class Page`n"
Put $seed $composition "class App`n"
Put $seed $snapshot 'immutable legacy database bytes'
Put $seed 'old.txt' "old content`n"
Put $seed 'old-large.kt' ((1..401 | ForEach-Object { "// existing line $_" }) -join "`n")
foreach ($n in 1..8) { Put $seed "release/history-$n.apk" "historical-$n" }
$null = Git $seed @('init', '-q', '-b', 'fixture-main')
$null = Git $seed @('config', 'user.name', 'Gate Fixtures')
$null = Git $seed @('config', 'user.email', 'gate-fixtures@invalid.local')
$null = Git $seed @('config', 'core.autocrlf', 'false')
$null = Git $seed @('config', 'commit.gpgsign', 'false')
$null = Git $seed @('config', 'core.hooksPath', '.git/no-hooks')
$null = Git $seed @('add', '.')
$null = Git $seed @('commit', '-qm', 'fixture baseline')
$script:base = Git $seed @('rev-parse', 'HEAD')
$null = Git $seed @('commit', '--allow-empty', '-qm', 'fixture head')

Run-Case 'clean-fixed-sha' {
    param($r)
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base, '-Title', 'ci: validate gates')) $true
    # Remove legacy reference only in clean control for old gate compatibility; the separate test requires its exemption.
    Put $r $ui 'class Legacy'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true '边界检查通过'
}
Run-Case 'invalid-base-pr' { param($r) Expect-Gate (Gate $r 'check-pr' @('-BaseRef', 'missing-base')) $false '基线|git|merge-base' }
Run-Case 'invalid-base-boundaries' { param($r) Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', 'missing-base')) $false '基线|git|merge-base' }
Run-Case 'empty-base' { param($r) Expect-Gate (Gate $r 'check-pr' @('-BaseRef', '')) $false '基线' }
Run-Case 'no-common-ancestor' {
    param($r)
    $null = Git $r @('checkout', '--orphan', 'other-history')
    $null = Git $r @('commit', '--allow-empty', '-qm', 'unrelated root')
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false 'git|merge-base'
}
Run-Case 'base-env-and-explicit-precedence' {
    param($r)
    Expect-Gate (Gate $r 'check-pr' @() @{ SHITI_BASE_REF = $base }) $true
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base) @{ SHITI_BASE_REF = 'missing' }) $true
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', '') @{ SHITI_BASE_REF = $base }) $false '基线'
}
Run-Case 'merge-base-not-target-tip' {
    param($r)
    $head = Git $r @('rev-parse', 'HEAD')
    $null = Git $r @('checkout', '-qb', 'base-side', $base)
    Put $r 'only-base-side.kt' 'class BaseSide'
    $null = Git $r @('add', '.')
    $null = Git $r @('commit', '-qm', 'base-side change')
    $side = Git $r @('rev-parse', 'HEAD')
    $null = Git $r @('checkout', '--detach', $head)
    $resolved = @(Probe $r $side 'Base')
    Expect ($resolved.Count -eq 1 -and $resolved[0] -ceq $base) 'must resolve common ancestor, not tip'
    Expect ((Probe $r $side).Count -eq 0) 'base-side-only files must not be changes'
}
Run-Case 'range-committed-index-worktree-untracked' {
    param($r)
    Put $r '已提交 空格.kt' 'class Committed'
    $null = Git $r @('add', '.')
    $null = Git $r @('commit', '-qm', 'candidate commit')
    Put $r '仅暂存.kt' 'class Indexed'
    $null = Git $r @('add', '仅暂存.kt')
    Delete-FixtureFile $r '仅暂存.kt'
    Put $r 'old.txt' 'worktree edit'
    Put $r '未跟踪 空格.kt' 'class Untracked'
    $paths = Probe $r $base
    foreach ($p in @('已提交 空格.kt', '仅暂存.kt', 'old.txt', '未跟踪 空格.kt')) { Expect ($p -cin $paths) "missing exact path $p" }
    $added = Probe $r $base 'Added'
    Expect ('old.txt' -cnotin $added) 'modified existing file must not be added'
}
Run-Case 'range-rename-both-ends' {
    param($r)
    $null = Git $r @('mv', '--', 'old.txt', '新名字 空格.txt')
    $paths = Probe $r $base
    Expect ('old.txt' -cin $paths -and '新名字 空格.txt' -cin $paths) 'rename must include old and new paths'
    Expect ((Probe $r $base 'Added').Count -eq 0) 'pure staged rename must not be new'
}
Run-Case 'range-untracked-move' {
    param($r)
    Put $r '移动 old.kt' ([IO.File]::ReadAllText((Join-Path $r 'old-large.kt')))
    Delete-FixtureFile $r 'old-large.kt'
    $paths = Probe $r $base
    Expect ('old-large.kt' -cin $paths -and '移动 old.kt' -cin $paths) 'untracked move must include both paths'
    Expect ('移动 old.kt' -cnotin (Probe $r $base 'Added')) 'identical moved blob must not be new'
}
Run-Case 'range-copy-is-new' {
    param($r)
    Put $r 'copy.kt' ([IO.File]::ReadAllText((Join-Path $r 'old-large.kt')))
    Expect ('copy.kt' -cin (Probe $r $base 'Added')) 'copy must stay new when old path exists'
}
Run-Case 'range-unmerged-fails-closed' {
    param($r)
    $hash = Git $r @('rev-parse', "${base}:old.txt")
    $inputPath = Join-Path $r '.git/unmerged-input'
    [IO.File]::WriteAllText($inputPath, "100644 $hash 1`told.txt`n100644 $hash 2`told.txt`n100644 $hash 3`told.txt`n")
    $info = [Diagnostics.ProcessStartInfo]::new((Get-Command git -CommandType Application | Select-Object -First 1).Source)
    $info.WorkingDirectory = $r
    $info.UseShellExecute = $false
    $info.RedirectStandardInput = $true
    foreach ($a in @('update-index', '--index-info')) { $info.ArgumentList.Add($a) }
    $p = [Diagnostics.Process]::Start($info)
    $p.StandardInput.Write([IO.File]::ReadAllText($inputPath))
    $p.StandardInput.Close()
    $p.WaitForExit()
    Expect ($p.ExitCode -eq 0) 'cannot create conflict fixture'
    $p.Dispose()
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '冲突|unmerged'
}
Run-Case 'pr-untracked-forbidden' {
    param($r)
    foreach ($path in @('new.db', 'new.sqlite', 'new.sqlite3', 'new.apk', 'new.exe', 'new.msi', 'new.jks', 'new.keystore', 'new.p12', 'new.pfx', 'new.pem', 'new.key', 'secrets-dev.json', 'nested/credentials-prod.properties', 'apps/android/shared/data/src/commonMain/sqldelight/databases/2.db')) {
        Put $r $path 'fixture bytes'
        Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '不应.*(新增|提交|凭证)'
        Delete-FixtureFile $r $path
    }
}
Run-Case 'pr-index-forbidden-hidden-by-worktree' {
    param($r)
    Put $r '候选 程序.apk' 'bytes'
    $null = Git $r @('add', '候选 程序.apk')
    Delete-FixtureFile $r '候选 程序.apk'
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '不应'
}
Run-Case 'pr-committed-forbidden' {
    param($r)
    Put $r 'new.sqlite' 'bytes'
    $null = Git $r @('add', '.')
    $null = Git $r @('commit', '-qm', 'candidate forbidden file')
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '不应'
}
Run-Case 'pr-rename-forbidden' {
    param($r)
    $null = Git $r @('mv', '--', 'release/history-1.apk', 'release/renamed.apk')
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '不应'
}
Run-Case 'pr-snapshot-worktree' {
    param($r)
    Put $r $snapshot 'changed snapshot'
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '1\.db.*修改'
}
Run-Case 'pr-snapshot-index-hidden-by-worktree' {
    param($r)
    $old = [IO.File]::ReadAllText((Join-Path $r $snapshot))
    Put $r $snapshot 'staged changed snapshot'
    $null = Git $r @('add', $snapshot)
    Put $r $snapshot $old
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '暂存候选修改.*1\.db'
}
Run-Case 'pr-snapshot-deleted' {
    param($r)
    Delete-FixtureFile $r $snapshot
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '1\.db.*(缺失|移动)'
}
Run-Case 'pr-snapshot-index-delete-hidden' {
    param($r)
    $old = [IO.File]::ReadAllText((Join-Path $r $snapshot))
    $null = Git $r @('rm', '--cached', '--', $snapshot)
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '暂存.*(删除|缺失)'
    Expect ([IO.File]::ReadAllText((Join-Path $r $snapshot)) -ceq $old) 'fixture must keep worktree snapshot'
}
Run-Case 'pr-snapshot-moved' {
    param($r)
    $null = Git $r @('mv', '--', $snapshot, 'moved.db')
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base)) $false '1\.db.*(缺失|移动)'
}
Run-Case 'pr-snapshot-missing-from-base' {
    param($r)
    $null = Git $r @('rm', '--', $snapshot)
    $null = Git $r @('commit', '-qm', 'baseline without snapshot')
    $newBase = Git $r @('rev-parse', 'HEAD')
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $newBase)) $false '1\.db|git'
}
Run-Case 'pr-title-validation-and-text' {
    param($r)
    foreach ($title in @('feat: add port', 'fix(ui)!: protect state', 'ci(gates): check')) { Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base, '-Title', $title)) $true }
    foreach ($title in @('not conventional', 'fix: ', 'fix: trailing ', 'fix:  leading', ('fix: line' + "`n" + 'next'))) { Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base, '-Title', $title)) $false '标题' }
    $literal = 'ci: quotes " ` $(Set-Content title-executed.txt owned)'
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base) @{ PR_TITLE = $literal; GITHUB_EVENT_NAME = 'pull_request' }) $true
    Expect (-not (Test-Path -LiteralPath (Join-Path $r 'title-executed.txt'))) 'PR title executed as code'
    Expect-Gate (Gate $r 'check-pr' @('-BaseRef', $base) @{ GITHUB_EVENT_NAME = 'pull_request' }) $false '缺少标题'
}
Run-Case 'boundaries-grandfather-ui' { param($r) Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true '边界检查通过' }
Run-Case 'boundaries-ui-growth' {
    param($r)
    Put $r $ui "import com.shiti.quiz.data.QuizDatabase`nclass Legacy(val db: QuizDatabase, val added: QuizDatabase)`n"
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '增加 QuizDatabase'
}
Run-Case 'boundaries-index-ui-hidden' {
    param($r)
    $old = [IO.File]::ReadAllText((Join-Path $r $ui))
    Put $r $ui ($old + 'val added: StudyStore? = null')
    $null = Git $r @('add', $ui)
    Put $r $ui $old
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '暂存.*增加 StudyStore'
}
Run-Case 'boundaries-shared-ui-untracked' {
    param($r)
    Put $r 'apps/android/composeApp/src/desktopMain/kotlin/新 页面.kt' 'import com.shiti.quiz.data.SqlStudyRepository'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false 'SqlStudyRepository'
}
Run-Case 'boundaries-ui-wildcard-and-sqldelight' {
    param($r)
    foreach ($text in @('import com.shiti.quiz.data.*', 'import app.cash.sqldelight.db.SqlDriver')) {
        Put $r $composeUi $text
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false 'SQLDelight|数据实现通配'
    }
}
Run-Case 'boundaries-composition-exemption' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r $composition 'val appDatabase: QuizDatabase? = null'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true
}
Run-Case 'boundaries-ui-move-not-exempt' {
    param($r)
    $new = 'apps/android/app/src/native/java/com/shiti/quiz/ui/Moved.kt'
    $null = Git $r @('mv', '--', $ui, $new)
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '增加 QuizDatabase'
}
Run-Case 'boundaries-application-imports' {
    param($r)
    foreach ($text in @('import com.shiti.quiz.data.StudyStore', 'import app.cash.sqldelight.db.SqlDriver')) {
        Put $r 'apps/android/shared/application/src/commonMain/kotlin/New.kt' $text
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false 'application.*(导入|依赖)'
    }
}
Run-Case 'boundaries-build-directions' {
    param($r)
    foreach ($change in @(
        @($coreBuild, 'implementation(project(":shared:application"))', 'core|shared:application'),
        @($coreBuild, 'implementation(project(":shared:ai"))', 'core|shared:'),
        @($appBuild, 'implementation(project(":shared:data"))', 'application|shared:data'),
        @($appBuild, 'implementation(libs.sqldelight.runtime)', 'sqldelight'),
        @($dataBuild, 'plugins { id("shiti.kmp.library") }', 'shared:application'),
        @($importerBuild, 'plugins { id("shiti.kmp.library") }', 'core')
    )) {
        $old = [IO.File]::ReadAllText((Join-Path $r $change[0]))
        Put $r $change[0] $change[1]
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false $change[2]
        Put $r $change[0] $old
    }
}
Run-Case 'boundaries-assets-core-only-positive' {
    param($r)
    foreach ($service in @('ai', 'cloud')) {
        Put $r "apps/android/shared/$service/build.gradle.kts" 'plugins { id("shiti.kmp.library") }; dependencies { api(project(":shared:core")) }'
    }
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true
}
foreach ($service in @('ai', 'cloud')) {
    Run-Case "boundaries-assets-$service-parser-dependency" {
        param($r)
        Put $r "apps/android/shared/$service/build.gradle.kts" 'plugins { id("shiti.kmp.library") }; dependencies { api(project(":shared:core")); api(project(":shared:importer")) }'
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false 'shared:importer'
    }
    Run-Case "boundaries-assets-$service-staged-parser-dependency" {
        param($r)
        $path = "apps/android/shared/$service/build.gradle.kts"
        $old = [IO.File]::ReadAllText((Join-Path $r $path))
        Put $r $path ($old + 'dependencies { api(project(":shared:importer")) }')
        $null = Git $r @('add', $path)
        Put $r $path $old
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '暂存.*shared:importer'
    }
}
Run-Case 'boundaries-staged-build-hidden' {
    param($r)
    Put $r $ui 'class Legacy'
    $old = [IO.File]::ReadAllText((Join-Path $r $appBuild))
    Put $r $appBuild ($old + 'implementation(project(":shared:data"))')
    $null = Git $r @('add', $appBuild)
    Put $r $appBuild $old
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '暂存.*shared:data'
}
Run-Case 'boundaries-version-coordinate-scope' {
    param($r)
    foreach ($path in @('apps/android/desktopApp/build.gradle.kts', 'apps/android/buildLogic/new/build.gradle.kts')) {
        Put $r $path 'implementation("example:dependency:1.2.3")'
        Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '硬编码第三方'
        Delete-FixtureFile $r $path
    }
}
Run-Case 'boundaries-missing-required-build' {
    param($r)
    Delete-FixtureFile $r $appBuild
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '缺少构建文件'
}
Run-Case 'boundaries-new-401-and-400-lines' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r '新文件 空格.kt' ((1..401 | ForEach-Object { "// line $_" }) -join "`n")
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '超过 400 行'
    Put $r '新文件 空格.kt' ((1..400 | ForEach-Object { "// line $_" }) -join "`n")
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true
}
Run-Case 'boundaries-index-401-hidden' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r 'index-large.kt' ((1..401 | ForEach-Object { "// line $_" }) -join "`n")
    $null = Git $r @('add', 'index-large.kt')
    Put $r 'index-large.kt' 'class ShortWorktree'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '暂存.*超过 400 行'
}
Run-Case 'boundaries-pure-move-large' {
    param($r)
    Put $r $ui 'class Legacy'
    $null = Git $r @('mv', '--', 'old-large.kt', 'renamed-large.kt')
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true
}
Run-Case 'boundaries-untracked-move-large' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r 'untracked-large.kt' ([IO.File]::ReadAllText((Join-Path $r 'old-large.kt')))
    Delete-FixtureFile $r 'old-large.kt'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $true
}

Run-Case 'range-special-paths-and-move-count' {
    param($r)
    $special = "新 文件 [literal] '单引号.kt"
    Put $r $special 'class ExactPath'
    Expect ($special -cin (Probe $r $base)) 'literal path must not be split or interpreted as a wildcard'
    $text = [IO.File]::ReadAllText((Join-Path $r 'old-large.kt'))
    Put $r 'move-one.kt' $text
    Put $r 'move-two.kt' $text
    Delete-FixtureFile $r 'old-large.kt'
    $newMoves = @(Probe $r $base 'Added' | Where-Object { $_ -in @('move-one.kt', 'move-two.kt') })
    Expect ($newMoves.Count -eq 1) 'one deleted blob can excuse only one identical moved path'
}
Run-Case 'boundaries-untracked-edited-move-is-new' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r 'edited-move.kt' ([IO.File]::ReadAllText((Join-Path $r 'old-large.kt')) + "`n// added responsibility")
    Delete-FixtureFile $r 'old-large.kt'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '超过 400 行'
}
Run-Case 'boundaries-staged-only-coordinate' {
    param($r)
    Put $r $ui 'class Legacy'
    $path = 'apps/android/buildLogic/hidden/build.gradle.kts'
    Put $r $path 'implementation("example:dependency:1.2.3")'
    $null = Git $r @('add', $path)
    Delete-FixtureFile $r $path
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '暂存.*硬编码第三方'
}
Run-Case 'boundaries-root-coordinate' {
    param($r)
    Put $r $ui 'class Legacy'
    Put $r 'apps/android/build.gradle.kts' 'implementation("example:dependency:1.2.3")'
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '硬编码第三方'
}
Run-Case 'boundaries-staged-required-build-delete' {
    param($r)
    Put $r $ui 'class Legacy'
    $null = Git $r @('rm', '--cached', '--', $appBuild)
    Expect-Gate (Gate $r 'check-boundaries' @('-BaseRef', $base)) $false '缺少构建文件.*暂存'
}
Run-Case 'ci-title-and-baseline-wiring' {
    param($r)
    $workflow = [IO.File]::ReadAllText((Join-Path (Split-Path -Parent $ScriptsRoot) '.github/workflows/android-quality.yml'))
    Expect ($workflow -notmatch '(?m)^\s*run:.*\$\{\{\s*github\.event\.pull_request\.title') 'untrusted title must not be interpolated into run code'
    Expect ($workflow -match 'PR_TITLE:\s*\$\{\{ github\.event\.pull_request\.title \}\}') 'PR title must use environment'
    Expect ($workflow -match 'SHITI_BASE_REF:\s*\$\{\{ github\.event\.pull_request\.base\.sha \}\}') 'PR hygiene needs event base SHA'
    Expect ($workflow -match 'SHITI_BASE_REF:\s*\$\{\{ github\.event\.pull_request\.base\.sha \|\| github\.event\.before \}\}') 'boundary gate needs PR/push base SHA'
    Expect ($workflow -match '(?s)shared-and-desktop-tests:.*?fetch-depth: 0.*?shell: pwsh.*?run: ./scripts/tests/changed-gates.Tests.ps1') 'shared job must fetch history and run offline fixtures in pwsh'
}

if (-not $results.Count) { throw 'No fixture cases selected.' }
$failed = @($results | Where-Object { -not $_.Passed }).Count
$report = [pscustomobject]@{ Total = $results.Count; Passed = $results.Count - $failed; Failed = $failed; FixtureRoot = $fixtureRoot; SourceSHA256 = $script:sourceHashes; Cases = @($results); Invocations = @($script:invocations) }
if ($ReportPath) {
    [IO.File]::WriteAllText([IO.Path]::GetFullPath($ReportPath), ($report | ConvertTo-Json -Depth 6), [Text.UTF8Encoding]::new($false))
}
Write-Host "RESULT total=$($report.Total) passed=$($report.Passed) failed=$failed fixtures=$fixtureRoot"
if ($failed) { exit 1 }
