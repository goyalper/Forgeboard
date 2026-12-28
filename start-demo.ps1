# Starts ForgeBoard on this computer with the four demo logins turned on.
# For local use only: the demo passwords are public. See "Demo account" in README.md.
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$port = if ($env:PORT) { $env:PORT } else { '8080' }
$busy = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
if ($busy) {
    Write-Host "ForgeBoard (or another program) is already running on port $port." -ForegroundColor Yellow
    Write-Host 'Go to the window where you started it, press Ctrl+C, then run this again.'
    exit 1
}
$env:DEMO_USER_ENABLED = 'true'
Write-Host "Starting ForgeBoard with demo logins. When it is ready, open http://localhost:$port/login" -ForegroundColor Green
Write-Host '  Application owner     owner@demo.test'
Write-Host '  Company tech admin    admin@demo.test      company code: demo-company'
Write-Host '  Company manager       manager@demo.test    company code: demo-company'
Write-Host '  Employee / executive  employee@demo.test   company code: demo-company'
Write-Host '  The password for all four is in README.md, under "Demo account".'
mvn spring-boot:run
