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

# Verificar que el JDK existe antes de modificar nada
if (-not (Test-Path "$JDK_PATH\bin\java.exe")) {
    Write-Error "JDK 25 no encontrado en $JDK_PATH"
    Write-Error "Verifica que el directorio es correcto y que el JDK esta extraido."
    return
}

# Configurar JAVA_HOME y PATH solo para esta sesion
$env:JAVA_HOME = $JDK_PATH
$env:PATH = "$JDK_PATH\bin;$env:PATH"

Write-Host ""
Write-Host "=== Entorno Kanban activado ===" -ForegroundColor Cyan
Write-Host "JAVA_HOME : $env:JAVA_HOME" -ForegroundColor Green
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
