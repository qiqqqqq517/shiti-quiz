$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Invoke-Gate([string]$Name, [scriptblock]$Body) {
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    try {
        & $Body
        # 只有原生命令（gradlew.bat、git）才设置 $LASTEXITCODE；.ps1 子脚本统一用 throw 报错
        if ($LASTEXITCODE -ne 0) { throw "退出码 $LASTEXITCODE" }
    } catch {
        Write-Host "门禁失败：$Name —— $_" -ForegroundColor Red
        exit 1
    }
}

Push-Location (Join-Path $root 'apps/android')
try {
    $gradle = Join-Path $root 'apps/android/gradlew.bat'
    Invoke-Gate '脚本可解析' { & $gradle help --offline --quiet }
    Invoke-Gate '共享模块单测' { & $gradle :shared:application:desktopTest :shared:importer:desktopTest :shared:core:desktopTest :shared:data:desktopTest :shared:ai:desktopTest :shared:cloud:desktopTest --offline --quiet }
    Invoke-Gate '数据库迁移校验' { & $gradle :shared:data:verifyCommonMainQuizDatabaseMigration --offline --quiet }
    Invoke-Gate 'Compose 与桌面' { & $gradle :composeApp:desktopTest :desktopApp:test --offline --quiet }
    Invoke-Gate 'Android 单测' { & $gradle :app:testNativeDebugUnitTest --offline --quiet }
} finally { Pop-Location }

Invoke-Gate '外部解析器回归' { & (Join-Path $root 'test/native-parser-regression/run-external-regression.ps1') }
Invoke-Gate '夹具完整性' { & (Join-Path $root 'scripts/verify-fixtures.ps1') }
Invoke-Gate '依赖边界与文件体量' { & (Join-Path $root 'scripts/check-boundaries.ps1') }
Invoke-Gate 'PR 文件卫生' { & (Join-Path $root 'scripts/check-pr.ps1') }
Invoke-Gate '空白与行尾' { git -C $root -c core.safecrlf=false diff --check }

Write-Host "`n全部门禁通过" -ForegroundColor Green
