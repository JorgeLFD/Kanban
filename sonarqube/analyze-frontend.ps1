$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($env:SONAR_TOKEN)) {
    throw 'Define primero $env:SONAR_TOKEN en esta sesión de PowerShell. No se guarda en ningún archivo.'
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$frontend = Join-Path $repoRoot 'frontend'
$properties = Join-Path $frontend 'sonar-project.properties'

if (-not (Test-Path -LiteralPath $properties -PathType Leaf)) {
    throw "No se encontró el archivo de propiedades de SonarQube: $properties"
}

Set-Location $frontend

& npx --yes @sonar/scan@5.1.0
if ($LASTEXITCODE -ne 0) { throw 'El análisis del frontend terminó con error.' }
Write-Host 'Análisis del frontend enviado correctamente.'