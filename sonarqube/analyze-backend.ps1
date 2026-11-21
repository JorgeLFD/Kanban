$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($env:SONAR_TOKEN)) {
    throw 'Define primero $env:SONAR_TOKEN en esta sesión de PowerShell. No se guarda en ningún archivo.'
}

$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location (Join-Path $repoRoot 'backend')

Write-Host 'Compilando el backend y los tests sin ejecutarlos...'
& .\mvnw.cmd -B clean package -DskipTests
if ($LASTEXITCODE -ne 0) {
    throw 'La compilación del backend terminó con error. No se ejecutará el análisis Sonar.'
}

$mainClasses = Join-Path (Get-Location) 'target/classes'
$testClasses = Join-Path (Get-Location) 'target/test-classes'
if (-not (Test-Path -LiteralPath $mainClasses -PathType Container)) {
    throw "No se encontró el bytecode principal requerido para Sonar: $mainClasses"
}
if (-not (Test-Path -LiteralPath $testClasses -PathType Container)) {
    throw "No se encontró el bytecode de tests requerido para Sonar: $testClasses"
}

Write-Host 'Ejecutando el análisis Sonar del backend...'
& .\mvnw.cmd -B `
    org.sonarsource.scanner.maven:sonar-maven-plugin:5.8.0.7211:sonar `
    '-Dsonar.projectKey=kanban-backend' `
    '-Dsonar.projectName=kanban-backend' `
    '-Dsonar.host.url=http://localhost:9000'

if ($LASTEXITCODE -ne 0) { throw 'El análisis del backend terminó con error.' }
Write-Host 'Análisis del backend enviado correctamente.'