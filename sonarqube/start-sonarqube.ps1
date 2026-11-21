$ErrorActionPreference = 'Stop'

Set-Location $PSScriptRoot
docker compose up -d
if ($LASTEXITCODE -ne 0) { throw 'No se pudo arrancar SonarQube.' }

Write-Host 'SonarQube arrancado en http://localhost:9000.'
Write-Host 'El primer arranque puede tardar. Comprueba el estado con: .\status-sonarqube.ps1'