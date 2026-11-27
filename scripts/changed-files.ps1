# Shared read-only Git operations for the pilot boundary and file-hygiene gates.
# Capture UTF-8 stdout intact: NUL-separated paths may contain spaces or newlines.
function Invoke-PlanGit {
    param([string]$Root, [string[]]$Arguments)
    $git = Get-Command git -CommandType Application -ErrorAction Stop | Select-Object -First 1
    $info = [Diagnostics.ProcessStartInfo]::new()
    $info.FileName = $git.Source
    $info.WorkingDirectory = $Root
    $info.UseShellExecute = $false
    $info.RedirectStandardOutput = $true
    $info.RedirectStandardError = $true
    $info.StandardOutputEncoding = [Text.UTF8Encoding]::new($false)
    $info.StandardErrorEncoding = [Text.UTF8Encoding]::new($false)
    # Disable optional index refreshes: these gates never update the candidate index.
    $info.Environment['GIT_OPTIONAL_LOCKS'] = '0'
    foreach ($argument in (@('-C', $Root, '-c', 'core.quotepath=false', '-c', 'diff.autoRefreshIndex=false') + $Arguments)) {
        [void]$info.ArgumentList.Add($argument)
    }
    $process = [Diagnostics.Process]::Start($info)
    try {
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        $process.WaitForExit()
        $text = $stdout.GetAwaiter().GetResult()
        $errorText = $stderr.GetAwaiter().GetResult()
        if ($process.ExitCode -ne 0) {
            throw "git $($Arguments[0]) 失败，退出码 $($process.ExitCode)：$($errorText.Trim())"
        }
        return $text
    } finally { $process.Dispose() }
}

function Resolve-PlanBase {
    param([string]$Root, [string]$BaseRef = 'origin/main')
    if ([string]::IsNullOrWhiteSpace($BaseRef)) { throw '比较基线不能为空。' }
    $commit = (Invoke-PlanGit $Root @('rev-parse', '--verify', '--end-of-options', "$BaseRef^{commit}")).Trim()
    if ($commit -notmatch '\A[0-9a-f]{40,64}\z') { throw '比较基线未解析为唯一有效提交。' }
    $base = (Invoke-PlanGit $Root @('merge-base', '--all', $commit, 'HEAD')).Trim()
    if ($base -notmatch '\A[0-9a-f]{40,64}\z') { throw 'merge-base 未返回唯一有效提交，停止门禁。' }
    if (Invoke-PlanGit $Root @('ls-files', '--unmerged', '-z')) { throw '暂存区存在未解决冲突 (unmerged)，停止门禁。' }
    return $base
}

function Get-PlanDiffRecords {
    param([string]$Root, [string]$Base, [switch]$Cached)
    $arguments = @('diff', '--no-ext-diff', '--no-textconv', '--name-status', '-z', '--find-renames')
    if ($Cached) { $arguments += '--cached' }
    $arguments += @($Base, '--')
    $raw = Invoke-PlanGit $Root $arguments
    $tokens = $raw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries)
    for ($i = 0; $i -lt $tokens.Count;) {
        $status = $tokens[$i++]
        if ($status -notmatch '\A[ACDMRTUXB][0-9]*\z' -or $i -ge $tokens.Count) { throw 'Git 文件状态输出不完整。' }
        $first = $tokens[$i++]
        $oldPath = $null
        if ($status[0] -in @([char]'R', [char]'C')) {
            if ($i -ge $tokens.Count) { throw 'Git 重命名输出缺少目标路径。' }
            $oldPath = $first
            $first = $tokens[$i++]
        }
        [pscustomobject]@{ Status = $status; Path = $first; OldPath = $oldPath }
    }
}

function Get-PlanBlobId {
    param([string]$Root, [string]$Revision, [string]$Path)
    if ($Revision -eq ':') {
        $entry = Invoke-PlanGit $Root @('ls-files', '--stage', '-z', '--', ":(literal)$Path")
        if (-not $entry) { return $null }
        if ($entry -notmatch '\A[0-7]{6} ([0-9a-f]{40,64}) 0\t') { throw "暂存候选不是唯一 stage 0 文件：$Path" }
        return $Matches[1]
    }
    $hash = Invoke-PlanGit $Root @('ls-tree', '--format=%(objectname)', '-z', $Revision, '--', ":(literal)$Path")
    if (-not $hash) { return $null }
    $hash = $hash.TrimEnd([char]0)
    if ($hash -notmatch '\A[0-9a-f]{40,64}\z') { throw "基线文件对象不唯一：$Path" }
    return $hash
}

function Get-PlanChangedFiles {
    param([string]$Root, [string]$BaseRef = 'origin/main', [switch]$AddedOnly)
    $base = Resolve-PlanBase $Root $BaseRef
    $records = @(Get-PlanDiffRecords $Root $base)
    $records += @(Get-PlanDiffRecords $Root $base -Cached)
    $paths = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($record in $records) {
        if ($AddedOnly) {
            if ($record.Status -eq 'A') { [void]$paths.Add($record.Path) }
        } else {
            [void]$paths.Add($record.Path)
            if ($record.OldPath) { [void]$paths.Add($record.OldPath) }
        }
    }
    $raw = Invoke-PlanGit $Root @('ls-files', '--others', '--exclude-standard', '-z')
    $untracked = @($raw.Split([char]0, [StringSplitOptions]::RemoveEmptyEntries) | Sort-Object -CaseSensitive)
    # A deleted baseline blob may excuse one byte-identical untracked move, never a copy.
    $deletedBlobs = @{}
    if ($AddedOnly -and $untracked.Count) {
        $deletedPaths = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
        foreach ($record in $records) {
            if ($record.Status -eq 'D') { [void]$deletedPaths.Add($record.Path) }
        }
        foreach ($path in $deletedPaths) {
            $hash = Get-PlanBlobId $Root $base $path
            if ($hash) {
                if (-not $deletedBlobs.ContainsKey($hash)) { $deletedBlobs[$hash] = 0 }
                $deletedBlobs[$hash]++
            }
        }
    }
    foreach ($path in $untracked) {
        if ($AddedOnly -and $deletedBlobs.Count) {
            $hash = (Invoke-PlanGit $Root @('hash-object', "--path=$path", '--', $path)).Trim()
            if ($deletedBlobs.ContainsKey($hash) -and $deletedBlobs[$hash] -gt 0) {
                $deletedBlobs[$hash]--
                continue
            }
        }
        [void]$paths.Add($path)
    }
    return @($paths | Sort-Object -CaseSensitive)
}

function Get-PlanFileVersions {
    param([string]$Root, [string]$Path)
    $fullPath = Join-Path $Root $Path
    if (Test-Path -LiteralPath $fullPath -PathType Leaf) {
        $text = [IO.File]::ReadAllText($fullPath, [Text.Encoding]::UTF8)
        [pscustomobject]@{ Source = '工作树'; Text = $text; LineCount = Get-PlanLineCount $text }
    }
    $hash = Get-PlanBlobId $Root ':' $Path
    if ($hash) {
        $text = Invoke-PlanGit $Root @('cat-file', 'blob', $hash)
        [pscustomobject]@{ Source = '暂存'; Text = $text; LineCount = Get-PlanLineCount $text }
    }
}

function Get-PlanLineCount {
    param([AllowEmptyString()][string]$Text)
    if (-not $Text.Length) { return 0 }
    $count = [regex]::Matches($Text, '\r\n|\n|\r').Count
    if ($Text -notmatch '(?:\r\n|\n|\r)\z') { $count++ }
    return $count
}
