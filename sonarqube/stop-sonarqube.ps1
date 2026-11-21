$ErrorActionPreference = 'Stop'

Set-Location $PSScriptRoot
docker compose stop
if ($LASTEXITCODE -ne 0) { throw 'No se pudo detener SonarQube.' }

Write-Host 'SonarQube detenido. Los proyectos y resultados permanecen en sus volúmenes.'