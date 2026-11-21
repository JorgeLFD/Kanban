$ErrorActionPreference = 'Stop'

& (Join-Path $PSScriptRoot 'analyze-backend.ps1')
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& (Join-Path $PSScriptRoot 'analyze-frontend.ps1')
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }