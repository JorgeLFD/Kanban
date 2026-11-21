$ErrorActionPreference = 'Stop'

Set-Location $PSScriptRoot
docker compose ps
Write-Host ''
try {
    $status = Invoke-RestMethod -Uri 'http://localhost:9000/api/system/status' -TimeoutSec 5
    Write-Host ("Estado HTTP de SonarQube: {0}" -f $status.status)
} catch {
    Write-Host 'SonarQube todavía no responde o no está arrancado.'
}