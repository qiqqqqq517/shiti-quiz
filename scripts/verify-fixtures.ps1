$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$reg = Join-Path $root 'test/native-parser-regression'
$script:violations = [System.Collections.Generic.List[string]]::new()

$sampleFiles = Get-ChildItem -File (Join-Path $reg 'samples')
$expectedFiles = Get-ChildItem -File (Join-Path $reg 'expected') -Filter *.json

# 编号 = 文件名开头两位数字
$sampleByCase = @{}
foreach ($file in $sampleFiles) {
    if ($file.Name -notmatch '^(\d{2})_') { $script:violations.Add("样本文件名缺少 NN_ 前缀：$($file.Name)"); continue }
    $case = $Matches[1]
    $list = [System.Collections.Generic.List[string]]::new()
    if ($sampleByCase.ContainsKey($case)) { $list.AddRange([string[]]$sampleByCase[$case]) }
    $list.Add($file.Name)
    $sampleByCase[$case] = $list.ToArray()
}
$expectedByCase = @{}
foreach ($file in $expectedFiles) {
    if ($file.Name -notmatch '^(\d{2})_') { $script:violations.Add("期望文件名缺少 NN_ 前缀：$($file.Name)"); continue }
    $case = $Matches[1]
    if ($expectedByCase.ContainsKey($case)) { $script:violations.Add("编号 $case 在 expected 下有多个文件：$($expectedByCase[$case]), $($file.Name)") }
    $expectedByCase[$case] = $file.Name
}

foreach ($case in $expectedByCase.Keys) {
    if (-not $sampleByCase.ContainsKey($case)) { $script:violations.Add("用例 $case（$($expectedByCase[$case])）没有任何样本文件") }
}
foreach ($case in $sampleByCase.Keys) {
    if (-not $expectedByCase.ContainsKey($case)) { $script:violations.Add("样本 $($sampleByCase[$case] -join ', ') 没有对应的 expected 文件") }
    elseif ($sampleByCase[$case].Count -gt 2) { $script:violations.Add("用例 $case 有 $($sampleByCase[$case].Count) 个样本文件，最多 2 个（题目 + 答案）") }
}
$fixturesRoot = Join-Path $root 'test/fixtures'
if (Test-Path -LiteralPath $fixturesRoot) {
    foreach ($file in (Get-ChildItem -Recurse -File $fixturesRoot)) {
        if ($file.Length -eq 0) { $script:violations.Add("空文件：$($file.FullName)") }
        if ($file.Length -gt 20MB) { $script:violations.Add("超过 20 MB：$($file.FullName)") }
    }
}
if ($script:violations.Count) {
    $script:violations | ForEach-Object { Write-Host "VIOLATION: $_" -ForegroundColor Red }
    throw "$($script:violations.Count) 项违规"
}
Write-Host "夹具检查通过（用例 $($expectedByCase.Count) 个，样本文件 $($sampleFiles.Count) 个）"
