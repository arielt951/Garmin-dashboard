$ErrorActionPreference = "Stop"
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
$apk = Join-Path $PSScriptRoot "android\app\build\outputs\apk\debug\app-debug.apk"

if (-not (Test-Path $apk)) {
    Write-Error "APK not found at $apk. Build the Android project first."
}

Write-Host "Connected ADB devices:" -ForegroundColor Cyan
& $adb devices

Write-Host "Installing Garmin Live Dashboard APK..." -ForegroundColor Green
& $adb install -r $apk
Write-Host "Done! Open 'Garmin Live' on your Pixel 11." -ForegroundColor Green
