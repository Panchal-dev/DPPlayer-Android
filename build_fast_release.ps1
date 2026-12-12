param(
    [switch]$Install,
    [switch]$Fast,
    [switch]$SkipTests,
    [switch]$AllAbis
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

$modeLabel = if ($Fast) { "FastRelease (~1 min, Release smoothness, no R8 wait)" } else { "Full R8 Release (smallest 16 MB APK)" }
Write-Host "=== DP Player v3.0 - $modeLabel ===" -ForegroundColor Cyan

if (-not $SkipTests -and -not $Fast) {
    Write-Host "`n--- Step 1: Running Unit Tests ---" -ForegroundColor Cyan
    .\gradlew.bat testDebugUnitTest
    if ($LASTEXITCODE -ne 0) { throw "Unit tests failed" }
}

$gradleArgs = @()
if ($Fast) {
    $gradleArgs += "assembleFastRelease"
    $apkDir = "app\build\outputs\apk\fastRelease"
} else {
    $gradleArgs += "assembleRelease"
    $apkDir = "app\build\outputs\apk\release"
}
if (-not $AllAbis) {
    $gradleArgs += "-PsingleAbi=arm64-v8a"
}

Write-Host "`n--- Step 2: Running .\gradlew.bat $($gradleArgs -join ' ') ---" -ForegroundColor Cyan
& .\gradlew.bat @gradleArgs
if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }

Get-ChildItem "$apkDir\*.apk" | Format-Table Name, Length

if ($Install) {
    $adbCmd = Get-Command adb -ErrorAction SilentlyContinue
    $adb = if ($adbCmd) { $adbCmd.Source } else {
        @("C:\Android\platform-tools\adb.exe", (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe")) |
            Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -First 1
    }
    if (-not $adb) { throw "adb.exe not found." }
    & $adb start-server | Out-Null
    $devOut = (& $adb devices) -join "`n"
    if ($devOut -match "\tunauthorized") {
        Write-Host "[WAIT] Tap 'Allow' on your phone's USB debugging dialog..." -ForegroundColor Yellow
        Start-Sleep -Seconds 5
        $devOut = (& $adb devices) -join "`n"
    }
    if ($devOut -notmatch "\tdevice(\r|\n|$)") {
        Write-Host $devOut -ForegroundColor Yellow
        throw "Phone not authorized or disconnected. Unlock phone, tap Allow on USB debugging, and retry."
    }
    $abi = ((& $adb shell getprop ro.product.cpu.abi) | Out-String).Trim()
    if (-not $abi) { $abi = "arm64-v8a" }
    $apk = Get-ChildItem $apkDir -Filter "*$abi*.apk" | Select-Object -First 1
    if (-not $apk) { $apk = Get-ChildItem $apkDir -Filter "*.apk" | Select-Object -First 1 }
    Write-Host "`n--- Step 3: Installing $($apk.Name) onto phone ($abi) ---" -ForegroundColor Cyan
    & $adb install -r $apk.FullName
    if ($LASTEXITCODE -ne 0) { throw "Install failed. Existing app and data were preserved." }
    $id = (Get-Content "$apkDir/output-metadata.json" -Raw | ConvertFrom-Json).applicationId
    & $adb shell am start -n "$id/org.dpplayer.android.MainActivity"
    if ($LASTEXITCODE -ne 0) { throw "Launch failed" }
    Write-Host "Installed and launched DP Player." -ForegroundColor Green
}
