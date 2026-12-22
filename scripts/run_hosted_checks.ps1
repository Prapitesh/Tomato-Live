# Run from the project root in a Windows PowerShell 5.1 terminal.
# Only use an idle synthetic evaluation service and its mock signing value.
param([switch]$CheckOnly, [switch]$LoadOnly, [ValidateRange(1,32)][int]$PlacementWorkers = 16)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
$previousBase = [Environment]::GetEnvironmentVariable('BASE_URL', 'Process')
$previousSecret = [Environment]::GetEnvironmentVariable('WEBHOOK_SECRET', 'Process')
try {
    if ($CheckOnly) {
        Get-Command python -ErrorAction Stop | Out-Null
        foreach ($file in 'test.py', 'bonus.py', 'simulate.py') {
            if (-not (Test-Path (Join-Path 'scripts' $file))) { throw "Missing script: $file" }
        }
        Write-Host 'Runner configuration OK. No requests sent.'
        return
    }
    $mock = Read-Host 'Enter the mock webhook secret from the problem statement (input hidden)' -AsSecureString
    if ($mock.Length -eq 0) { throw 'No signing value entered; no test requests sent.' }
    $env:WEBHOOK_SECRET = [System.Net.NetworkCredential]::new('', $mock).Password
    if ([string]::IsNullOrWhiteSpace($env:WEBHOOK_SECRET)) { throw 'Empty signing value; no test requests sent.' }
    $env:BASE_URL = 'https://tomato-live-api-ul27.onrender.com'
    if (-not $LoadOnly) {
        Write-Host 'Running core lifecycle and payment checks...'
        python scripts/test.py
        if ($LASTEXITCODE -ne 0) { throw 'Core test failed. Bonus and load tests were not run.' }
        Write-Host 'Running bonus checks...'
        python scripts/bonus.py
        if ($LASTEXITCODE -ne 0) { throw 'Bonus test failed. Load test was not run.' }
    }
    Write-Host 'Waiting 65 seconds for prior synthetic riders to go offline...'
    Start-Sleep -Seconds 65
    Write-Host 'Running 100-rider, 300-order simulation...'
    python scripts/simulate.py 300 --placement-workers $PlacementWorkers
    if ($LASTEXITCODE -ne 0) { throw 'Load test failed. Review the output above.' }
    if ($LoadOnly) { Write-Host 'PASS: hosted load test passed.' }
    else { Write-Host 'PASS: all hosted test scripts passed.' }
}
finally {
    [Environment]::SetEnvironmentVariable('BASE_URL', $previousBase, 'Process')
    [Environment]::SetEnvironmentVariable('WEBHOOK_SECRET', $previousSecret, 'Process')
    Pop-Location
}
