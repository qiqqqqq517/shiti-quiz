[CmdletBinding()]
param(
    [string]$BaseRef = 'origin/main',
    [string]$SourceRoot = (Split-Path -Parent $PSScriptRoot),
    [switch]$Fresh,
    [switch]$Packaging,
    [switch]$Offline,
    [string]$ReleasedRef = ''
)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
if ($PSVersionTable.PSVersion.Major -lt 7) { throw '请使用 pwsh 7 运行此脚本。' }
if (-not $PSBoundParameters.ContainsKey('BaseRef') -and $env:SHITI_BASE_REF) { $BaseRef = $env:SHITI_BASE_REF }
$originalLocation = (Get-Location).Path
$declaredRoot = [IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))
$source = [IO.Path]::GetFullPath($SourceRoot)
$android = Join-Path $source 'apps/android'
$gradle = Join-Path $android 'gradlew.bat'
$git = (Get-Command git -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
$pwsh = (Get-Command pwsh -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source

function Invoke-Native {
    param([string]$FilePath, [string[]]$Arguments)
    & $FilePath @Arguments
    $nativeExit = $LASTEXITCODE
    if ($nativeExit -ne 0) { throw "命令失败（退出码 $nativeExit）：$FilePath $($Arguments -join ' ')" }
}
# Reject another checkout before creating any evidence or temporary directories.
if (-not (Test-Path -LiteralPath $gradle -PathType Leaf)) { throw "源根缺少 apps/android/gradlew.bat：$source" }
$identities = @(foreach ($candidate in @($declaredRoot, $source)) {
    $identity = @(Invoke-Native $git @('-C', $candidate, 'rev-parse', '--absolute-git-dir'))
    if ($identity.Count -ne 1) { throw "无法确认源根的 Git 身份：$candidate" }
    [IO.Path]::GetFullPath($identity[0].Trim()).TrimEnd('\', '/')
})
if ($identities[0] -ne $identities[1]) { throw 'SourceRoot 属于另一工作树，尚未创建任何验证文件。' }
$prefix = (@(Invoke-Native $git @('-C', $source, 'rev-parse', '--show-prefix')) -join '').Trim()
if ($prefix) { throw 'SourceRoot 必须是该工作树根目录，尚未创建任何验证文件。' }
foreach ($relative in @('apps/android/gradlew.bat', 'apps/android/settings.gradle.kts', 'apps/android/shared/core/build.gradle.kts')) {
    if ((Get-FileHash -LiteralPath (Join-Path $source $relative)).Hash -ne
        (Get-FileHash -LiteralPath (Join-Path $declaredRoot $relative)).Hash) { throw "SourceRoot 文件指纹不同：$relative" }
}
$runId = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 6)
$runDir = Join-Path $source ".reports/drafts/refactor-validation/$runId"
$tempDir = Join-Path $source ".reports/drafts/tmp/$runId"
New-Item -ItemType Directory -Path $runDir, $tempDir -Force | Out-Null
$environmentNames = @('SHITI_TEST_TMP', 'TEMP', 'TMP', 'SKIKO_RENDER_API',
    'SHITI_REGRESSION_ACTUAL_DIR', 'SHITI_GRADLE', 'ANDROID_HOME', 'ANDROID_SDK_ROOT', 'GIT_OPTIONAL_LOCKS')
$savedEnvironment = @{}
foreach ($name in $environmentNames) { $savedEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
$gateRows = [Collections.Generic.List[object]]::new()
$overall = 'Running'
$failure = $null
$testSummary = $null
$base = $null
$head = $null
$started = [DateTime]::UtcNow
$python = $null
$pythonPrefix = @()
$testTasks = [ordered]@{
    'shared/application' = 'desktopTest'; 'shared/importer' = 'desktopTest'
    'shared/core' = 'desktopTest'; 'shared/data' = 'desktopTest'
    'shared/ai' = 'desktopTest'; 'shared/cloud' = 'desktopTest'
    'composeApp' = 'desktopTest'; 'desktopApp' = 'test'; 'app' = 'testNativeDebugUnitTest'
}

function Write-Utf8([string]$Path, [string]$Text) {
    [IO.File]::WriteAllText($Path, $Text, [Text.UTF8Encoding]::new($false))
}
function Save-Status {
    $document = [ordered]@{
        status = $overall; failure = $failure; sourceRoot = $source; gitDirectory = $identities[1]
        head = $head; requestedBase = $BaseRef; mergeBase = $base
        fresh = [bool]$Fresh; offline = [bool]$Offline
        packaging = $(if ($Packaging) { 'Requested' } else { 'NotRequested' })
        startedUtc = $started.ToString('o'); updatedUtc = [DateTime]::UtcNow.ToString('o')
        elapsedSeconds = [Math]::Round(([DateTime]::UtcNow - $started).TotalSeconds, 2)
        gates = @($gateRows.ToArray()); tests = $testSummary
    }
    Write-Utf8 (Join-Path $runDir 'status.json') ($document | ConvertTo-Json -Depth 10)
}
function Invoke-Gate([string]$Name, [scriptblock]$Body) {
    $row = [ordered]@{ name = $Name; status = 'Running'; seconds = 0; error = $null }
    $gateRows.Add($row)
    $watch = [Diagnostics.Stopwatch]::StartNew()
    $log = Join-Path $runDir ('{0:D2}-{1}.log' -f $gateRows.Count, $Name)
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    Save-Status
    try {
        & $Body 2>&1 | Tee-Object -FilePath $log | Out-Host
        $row.status = 'Passed'
    } catch {
        $row.status = 'Failed'
        $row.error = $_.Exception.Message
        [IO.File]::AppendAllText($log, ($row.error + [Environment]::NewLine), [Text.UTF8Encoding]::new($false))
        throw
    } finally {
        $watch.Stop()
        $row.seconds = [Math]::Round($watch.Elapsed.TotalSeconds, 2)
        Save-Status
    }
}
function Invoke-Gradle([string[]]$Tasks, [string]$ProjectDir = $android) {
    $arguments = @('--project-dir', $ProjectDir, '--console=plain') + $Tasks
    if ($Fresh) { $arguments += @('--rerun-tasks', '--no-build-cache') }
    if ($Offline) { $arguments += '--offline' }
    Invoke-Native $gradle $arguments
}
function Invoke-ScriptGate([string]$RelativePath, [string[]]$Arguments = @()) {
    # A separate pwsh makes both throw and explicit exit propagate reliably.
    Invoke-Native $pwsh (@('-NoLogo', '-NoProfile', '-File', (Join-Path $source $RelativePath)) + $Arguments)
}
function Read-TestEvidence {
    $rows = @(foreach ($module in $testTasks.Keys) {
        $folder = Join-Path $android "$module/build/test-results/$($testTasks[$module])"
        $files = @(if (Test-Path -LiteralPath $folder) { Get-ChildItem -LiteralPath $folder -File -Filter 'TEST-*.xml' })
        $row = [ordered]@{ module = $module; total = 0L; failed = 0L; errors = 0L; skipped = 0L; passed = 0L
            xmlFiles = $files.Count; xmlWrittenThisRun = 0; reusedXml = 0 }
        foreach ($file in $files) {
            $xml = [xml]::new()
            $xml.XmlResolver = $null
            $xml.Load($file.FullName)
            $suites = @($xml.SelectNodes('/testsuite | /testsuites/testsuite'))
            if ($suites.Count -eq 0) { throw "测试 XML 没有 testsuite：$($file.FullName)" }
            foreach ($suite in $suites) {
                foreach ($pair in @(@('tests', 'total'), @('failures', 'failed'), @('errors', 'errors'), @('skipped', 'skipped'))) {
                    $value = $suite.GetAttribute($pair[0])
                    if ($value -notmatch '^\d+$') { throw "测试 XML 的 $($pair[0]) 无效：$($file.FullName)" }
                    $row[$pair[1]] += [long]$value
                }
            }
            if ($file.LastWriteTimeUtc -ge $started) { $row.xmlWrittenThisRun++ } else { $row.reusedXml++ }
        }
        $row.passed = $row.total - $row.failed - $row.errors - $row.skipped
        if ($row.passed -lt 0) { throw "测试 XML 计数不一致：$module" }
        [PSCustomObject]$row
    })
    $reusedTasks = @(Get-ChildItem -LiteralPath $runDir -File -Filter '*.log' |
        Select-String -Pattern '^> Task .*:(desktopTest|test|testNativeDebugUnitTest) (UP-TO-DATE|FROM-CACHE)$' |
        ForEach-Object { $_.Line } | Sort-Object -Unique)
    $script:testSummary = [ordered]@{
        total = [long](($rows | Measure-Object total -Sum).Sum)
        passed = [long](($rows | Measure-Object passed -Sum).Sum)
        failed = [long](($rows | Measure-Object failed -Sum).Sum)
        errors = [long](($rows | Measure-Object errors -Sum).Sum)
        skipped = [long](($rows | Measure-Object skipped -Sum).Sum)
        modules = $rows; reusedTestTasks = $reusedTasks
        note = 'XML 是现有结果汇总；旧 XML、UP-TO-DATE/FROM-CACHE 均不代表本次重新执行测试。'
    }
}
function Assert-TestEvidence {
    Read-TestEvidence
    if (@($testSummary.modules | Where-Object { $_.xmlFiles -eq 0 -or $_.total -eq 0 }).Count -gt 0) {
        throw '部分必需测试任务缺少 XML 或没有执行任何用例。'
    }
    if ($testSummary.failed -gt 0 -or $testSummary.errors -gt 0) { throw '测试 XML 中仍有失败或错误。' }
    if ($Fresh -and (@($testSummary.modules | Where-Object { $_.reusedXml -gt 0 }).Count -gt 0 -or $testSummary.reusedTestTasks.Count -gt 0)) {
        throw 'Fresh 模式检测到旧 XML 或缓存测试任务，不能声称本次全量重跑。'
    }
}
function Save-Hashes([string]$Name, [IO.FileInfo[]]$Files) {
    if ($Files.Count -eq 0) { throw "没有产生 $Name 对应的构建产物。" }
    $rows = @(foreach ($file in $Files) {
        if ($file.Length -eq 0) { throw "空构建产物：$($file.FullName)" }
        if ($Fresh -and $file.LastWriteTimeUtc -lt $started) { throw "Fresh 构建产物仍为旧文件：$($file.FullName)" }
        $hash = Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256
        '{0}  {1}  bytes={2}' -f $hash.Hash, $hash.Path, $file.Length
    })
    Write-Utf8 (Join-Path $runDir $Name) ($rows -join [Environment]::NewLine)
    $rows | Write-Output
}

try {
    Set-Location -LiteralPath $source
    $env:SHITI_TEST_TMP = $tempDir; $env:TEMP = $tempDir; $env:TMP = $tempDir
    $env:SKIKO_RENDER_API = 'SOFTWARE'
    $env:SHITI_REGRESSION_ACTUAL_DIR = Join-Path $runDir 'parser-actual'
    $env:SHITI_GRADLE = $gradle
    $env:GIT_OPTIONAL_LOCKS = '0'
    Invoke-Gate 'Environment-and-base' {
        $script:base = (@(Invoke-Native $git @('-C', $source, 'merge-base', $BaseRef, 'HEAD')) -join '').Trim()
        $script:head = (@(Invoke-Native $git @('-C', $source, 'rev-parse', 'HEAD')) -join '').Trim()
        if ($base -notmatch '^[0-9a-f]{40,64}$') { throw '未能解析本轮 merge-base。' }
        if (-not $env:JAVA_HOME) { throw '缺少 JAVA_HOME；请指向完整 JDK 17 或 21。' }
        $java = Join-Path $env:JAVA_HOME 'bin/java.exe'
        if (-not (Test-Path -LiteralPath $java -PathType Leaf)) { throw 'JAVA_HOME 下没有 bin/java.exe。' }
        $version = @(Invoke-Native $java @('-version') 2>&1)
        $version | Write-Output
        if (($version -join "`n") -notmatch 'version "(?:17|21)(?:\.|\")') { throw '当前 Gradle 8.7 验证环境要求 JDK 17 或 21。' }
        $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }
        if (-not $sdk) { throw '缺少 Android SDK 根目录。' }
        $api37Jars = @(
            (Join-Path $sdk 'platforms/android-37/android.jar'),
            (Join-Path $sdk 'platforms/android-37.0/android.jar')
        )
        if (-not ($api37Jars | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf })) {
            throw '缺少 Android API 37 SDK（platforms/android-37 或 android-37.0）。'
        }
        if ($env:ANDROID_HOME -and $env:ANDROID_SDK_ROOT -and
            [IO.Path]::GetFullPath($env:ANDROID_HOME).TrimEnd('\', '/') -ne [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT).TrimEnd('\', '/')) {
            throw 'ANDROID_HOME 与 ANDROID_SDK_ROOT 不一致。'
        }
        $env:ANDROID_HOME = $sdk; $env:ANDROID_SDK_ROOT = $sdk
        $pythonCommand = Get-Command python -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($pythonCommand) { $script:python = $pythonCommand.Source } else {
            $script:python = (Get-Command py -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
            $script:pythonPrefix = @('-3')
        }
        Invoke-Native $python ($pythonPrefix + @('--version'))
        if ($Packaging) {
            if (-not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/jpackage.exe'))) { throw 'Packaging 需要完整 JDK 的 jpackage.exe。' }
            foreach ($tool in @('candle.exe', 'light.exe')) {
                $command = Get-Command $tool -CommandType Application -ErrorAction Stop | Select-Object -First 1
                if ([Diagnostics.FileVersionInfo]::GetVersionInfo($command.Source).FileMajorPart -ne 3) { throw "Packaging 需要 WiX 3：$tool" }
            }
        }
        Write-Output "SourceRoot=$source; merge-base=$base; HEAD=$head; Fresh=$([bool]$Fresh); Packaging=$([bool]$Packaging); Offline=$([bool]$Offline); ReleasedRef=$ReleasedRef"
        if ($Packaging -and [string]::IsNullOrWhiteSpace($ReleasedRef)) {
            throw 'Packaging 必须提供最新已发布版本标签：-ReleasedRef vX.Y.Z-native。'
        }
    }
    Invoke-Gate 'Release-version-contract' {
        Invoke-Native $python ($pythonPrefix + @('-B', '-m', 'unittest', 'discover', '-s', (Join-Path $source 'scripts/tests'), '-p', 'test_release_version.py', '-v'))
    }
    if (-not [string]::IsNullOrWhiteSpace($ReleasedRef)) {
        Invoke-Gate 'Release-version-upgrade-preflight' {
            Invoke-Native $python ($pythonPrefix + @('-B', (Join-Path $source 'scripts/check-release-version.py'), '--released-ref', $ReleasedRef))
        }
    }
    Invoke-Gate 'Fixture-integrity' { Invoke-ScriptGate 'scripts/verify-fixtures.ps1' }
    Invoke-Gate 'PR-hygiene' { Invoke-ScriptGate 'scripts/check-pr.ps1' @('-BaseRef', $base) }
    Invoke-Gate 'Dependency-boundaries' { Invoke-ScriptGate 'scripts/check-boundaries.ps1' @('-BaseRef', $base) }
    Invoke-Gate 'Gradle-configuration' { Invoke-Gradle @('help', '--offline') }
    Invoke-Gate 'Shared-six-tests' {
        Invoke-Gradle @(':shared:application:desktopTest', ':shared:importer:desktopTest', ':shared:core:desktopTest',
            ':shared:data:desktopTest', ':shared:ai:desktopTest', ':shared:cloud:desktopTest')
    }
    Invoke-Gate 'Database-migrations' { Invoke-Gradle @(':shared:data:verifyCommonMainQuizDatabaseMigration') }
    Invoke-Gate 'Compose-and-desktop-tests' { Invoke-Gradle @(':composeApp:desktopTest', ':desktopApp:test') }
    Invoke-Gate 'Android-tests' { Invoke-Gradle @(':app:testNativeDebugUnitTest') }
    Invoke-Gate 'Parser-regression' {
        $regression = Join-Path $source 'test/native-parser-regression'
        Invoke-Gradle @('run') (Join-Path $regression 'runner')
        Invoke-Native $python ($pythonPrefix + @((Join-Path $regression 'tools/compare_regression.py')))
    }
    Invoke-Gate 'Android-lint-and-builds' {
        Invoke-Gradle @(':app:lintNativeDebug', ':app:lintNativeRelease', ':app:assembleNativeDebug', ':app:assembleNativeRelease')
    }
    Invoke-Gate 'Desktop-jar' { Invoke-Gradle @(':desktopApp:jar') }
    if ($Packaging) {
        Invoke-Gate 'Windows-packages' {
            Invoke-Gradle @(':desktopApp:packageExe', ':desktopApp:packageMsi')
            foreach ($extension in @('exe', 'msi')) {
                $folder = Join-Path $android "desktopApp/build/compose/binaries/main/$extension"
                $packages = @(Get-ChildItem -LiteralPath $folder -File -Filter "*.$extension")
                Save-Hashes "$extension-sha256.txt" $packages
            }
        }
    }
    # Packaging can rebuild the JAR; fingerprint only after all Gradle tasks finish.
    Invoke-Gate 'Artifact-evidence' {
        $apk = Join-Path $android 'app/build/outputs/apk/native/debug/app-native-debug.apk'
        if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) { throw 'Debug APK 缺失。' }
        Save-Hashes 'apk-sha256.txt' @(Get-Item -LiteralPath $apk)
        $release = @(Get-ChildItem -LiteralPath (Join-Path $android 'app/build/outputs/apk/native/release') -File -Filter '*.apk')
        Save-Hashes 'release-apk-sha256.txt' $release
        $jars = @(Get-ChildItem -LiteralPath (Join-Path $android 'desktopApp/build/libs') -File -Filter '*.jar')
        Save-Hashes 'desktop-jar-sha256.txt' $jars
    }
    Invoke-Gate 'Whitespace' {
        Invoke-Native $git @('-C', $source, '-c', 'core.safecrlf=false', '-c', 'diff.autoRefreshIndex=false', 'diff', '--check', $base)
        Invoke-Native $git @('-C', $source, '-c', 'core.safecrlf=false', '-c', 'diff.autoRefreshIndex=false', 'diff', '--cached', '--check', $base)
    }
    Invoke-Gate 'Test-evidence' { Assert-TestEvidence }
    $overall = 'Passed'
} catch {
    $overall = 'Failed'
    $failure = $_.Exception.Message
} finally {
    try {
        try { Read-TestEvidence } catch {
            $overall = 'Failed'
            $failure = (@($failure, $_.Exception.Message) | Where-Object { $_ }) -join '; '
        }
        Save-Status
        $text = @("整体门禁状态：$overall", "失败：$failure", "SourceRoot=$source; merge-base=$base; Fresh=$([bool]$Fresh)")
        if ($testSummary) {
            $text += ($testSummary.modules | Format-Table -AutoSize | Out-String)
            $text += "total=$($testSummary.total) passed=$($testSummary.passed) failed=$($testSummary.failed) errors=$($testSummary.errors) skipped=$($testSummary.skipped)"
            $text += $testSummary.note
            $text += $testSummary.reusedTestTasks
        }
        Write-Utf8 (Join-Path $runDir 'tests.txt') ($text -join [Environment]::NewLine)
    } finally {
        Set-Location -LiteralPath $originalLocation
        foreach ($name in $environmentNames) {
            if ($null -eq $savedEnvironment[$name]) {
                Remove-Item -LiteralPath "Env:$name" -ErrorAction SilentlyContinue
            } else {
                [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], 'Process')
            }
        }
    }
}
if ($overall -ne 'Passed') { throw "门禁未通过：$failure；证据：$runDir。请保持同一源根，不要混用或自动清理缓存。" }
Write-Host "`n全部门禁通过。total=$($testSummary.total) passed=$($testSummary.passed) skipped=$($testSummary.skipped)。证据：$runDir" -ForegroundColor Green
