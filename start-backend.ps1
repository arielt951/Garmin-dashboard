$ErrorActionPreference = "Stop"
$backendDir = Join-Path $PSScriptRoot "backend"
$uvicorn = Join-Path $backendDir ".venv\Scripts\uvicorn.exe"

Write-Host "Starting Garmin Live Dashboard Backend on port 8080..." -ForegroundColor Cyan
$ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object -ExpandProperty IPAddress -Unique

Write-Host "Local preview: http://127.0.0.1:8080/" -ForegroundColor Green
foreach ($ip in $ips) {
    Write-Host "Pixel 11 URL:  http://${ip}:8080" -ForegroundColor Yellow
}

Set-Location $backendDir
& $uvicorn app:app --host 0.0.0.0 --port 8080
