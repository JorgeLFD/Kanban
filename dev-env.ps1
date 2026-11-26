# dev-env.ps1 — Activa el entorno de desarrollo de Kanban para la sesion actual.
#
# Uso obligatorio (el punto inicial carga el script en la sesion actual):
#   . .\dev-env.ps1
#
# Si ejecutas el script sin el punto (.\dev-env.ps1), se ejecuta en un proceso
# hijo y las variables NO afectan a la sesion actual.
#
# Este script NUNCA modifica variables de entorno globales del sistema.
# Solo afecta a la sesion de PowerShell en la que se ejecuta.

$JDK_PATH = "C:\dev\tools\jdk-25"
$SCRIPT_DIR = Split-Path -Parent $MyInvocation.MyCommand.Path
$ENV_FILE = Join-Path $SCRIPT_DIR ".env"

# Verificar que el JDK existe antes de modificar nada
if (-not (Test-Path "$JDK_PATH\bin\java.exe")) {
    Write-Error "JDK 25 no encontrado en $JDK_PATH"
    Write-Error "Verifica que el directorio es correcto y que el JDK esta extraido."
    return
}

# Configurar JAVA_HOME y PATH solo para esta sesion
$env:JAVA_HOME = $JDK_PATH
$env:PATH = "$JDK_PATH\bin;$env:PATH"

# Cargar variables del archivo .env (si existe)
# Las variables del .env se establecen en la sesion actual.
# Las lineas en blanco y los comentarios (#) se ignoran.
if (Test-Path $ENV_FILE) {
    Get-Content $ENV_FILE | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith('#')) {
            $parts = $line.Split('=', 2)
            if ($parts.Length -eq 2) {
                $varName  = $parts[0].Trim()
                $varValue = $parts[1].Trim()
                Set-Item -Path "Env:$varName" -Value $varValue
            }
        }
    }
    Write-Host ".env cargado desde: $ENV_FILE" -ForegroundColor DarkGray
} else {
    Write-Warning ".env no encontrado en $ENV_FILE"
    Write-Warning "Copia .env.example a .env y ajusta los valores antes de arrancar."
}

# Tiempo real en desarrollo: el frontend (ng serve) corre en otro puerto que el
# backend, asi que el backend debe aceptar el WebSocket desde ese origen.
# Solo se fija aqui, en el script de desarrollo, y solo si .env no da otro valor:
# en produccion no se ejecuta este script y la lista queda vacia (mismo origen).
if (-not $env:WEBSOCKET_ALLOWED_ORIGINS) {
    $env:WEBSOCKET_ALLOWED_ORIGINS = "http://localhost:4200"
}

Write-Host ""
Write-Host "=== Entorno Kanban activado ===" -ForegroundColor Cyan
Write-Host "JAVA_HOME  : $env:JAVA_HOME" -ForegroundColor Green
Write-Host "SERVER_PORT: $env:SERVER_PORT" -ForegroundColor Green
Write-Host "WEBSOCKET  : $env:WEBSOCKET_ALLOWED_ORIGINS" -ForegroundColor Green
Write-Host ""

# Mostrar versiones como verificacion
Write-Host "--- java -version ---" -ForegroundColor Yellow
& java -version

Write-Host ""
Write-Host "--- javac -version ---" -ForegroundColor Yellow
& javac -version

Write-Host ""
Write-Host "Para desactivar el entorno, cierra esta terminal o abre una nueva." -ForegroundColor DarkGray
Write-Host ""
