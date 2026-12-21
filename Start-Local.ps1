$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$psql = 'C:\Program Files\PostgreSQL\18\bin\psql.exe'
$Host.UI.RawUI.WindowTitle = 'Tomato Live - Local PostgreSQL setup'
Write-Host 'Tomato Live - localhost:5432 - PostgreSQL user postgres'
$pass = Read-Host 'Enter your local postgres password (hidden)' -AsSecureString
try {
    $env:PGPASSWORD = [Net.NetworkCredential]::new('', $pass).Password
    $exists = & $psql -X -w -h localhost -U postgres -d postgres -Atc "select 1 from pg_database where datname='tomato_live'"
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL login failed' }
    if ($exists -ne '1') {
        & $psql -X -w -h localhost -U postgres -d postgres -c 'CREATE DATABASE tomato_live'
        if ($LASTEXITCODE -ne 0) { throw 'Database creation failed' }
    }
    $env:DB_PASSWORD = $env:PGPASSWORD
    $env:DB_URL = 'jdbc:postgresql://localhost:5432/tomato_live'
    $env:DB_USER = 'postgres'
    $env:JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    $env:WEBHOOK_SECRET = [guid]::NewGuid().ToString('N')
    $env:EVAL_ENABLED = 'true'
    $env:PORT = '8091'
    Write-Host 'Applying Flyway migrations. Open http://localhost:8091/docs when started.'
    mvn spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
} finally {
    Remove-Item Env:PGPASSWORD,Env:DB_PASSWORD,Env:JWT_SECRET,Env:WEBHOOK_SECRET -ErrorAction SilentlyContinue
}
