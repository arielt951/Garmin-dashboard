$ErrorActionPreference = "Stop"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$releaseApk = Join-Path $PSScriptRoot "android\app\build\outputs\apk\release\app-release.apk"
$debugApk = Join-Path $PSScriptRoot "android\app\build\outputs\apk\debug\app-debug.apk"

$apk = if (Test-Path $releaseApk) { $releaseApk } elseif (Test-Path $debugApk) { $debugApk } else { $null }
if (-not $apk) {
    Write-Error "No APK found. Build the Android project first."
}

Write-Host "Connected ADB devices:" -ForegroundColor Cyan
& $adb devices

Write-Host "Installing $(Split-Path -Leaf $apk)..." -ForegroundColor Green
$out = & $adb install -r $apk 2>&1
if ($LASTEXITCODE -ne 0 -and ($out -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE")) {
    Write-Host "Replacing previous debug signature with signed Release APK..." -ForegroundColor Yellow
    & $adb uninstall com.garmin.pixeldashboard | Out-Null
    & $adb install $apk
} elseif ($LASTEXITCODE -ne 0) {
    Write-Error ($out | Out-String)
}
Write-Host "Done! Open 'Garmin Live' on your Pixel 11 and sign in with Garmin." -ForegroundColor Green
