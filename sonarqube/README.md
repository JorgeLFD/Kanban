# SonarQube local de Kanban

Esta configuración es independiente de `C:\dev\kanban\compose.yaml`. Usa la
imagen oficial `sonarqube` Community Build, fijada al digest de la versión
descargada (`26.11.0.134175`), H2 integrado para evaluación local y cuatro
volúmenes Docker propios. Sólo publica `127.0.0.1:9000`.

## Requisitos comprobados

- Docker Engine `29.8.0`; Compose `v5.5.1`.
- Docker Desktop Linux/WSL2: `vm.max_map_count=262144`, suficiente para
  Elasticsearch; `nofile=10240`.
- Docker Desktop dispone de aproximadamente 15.5 GiB y 8 CPU.
- Java `25.0.5.0.3` y Maven `3.8.6` para el backend.
- Node `24.22.1`, npm `11.19.0`, Angular CLI `22.2.5` y TypeScript `6.0.2`.

No se han cambiado parámetros globales de Windows, WSL2, Java, Node o npm.

## Arranque y acceso

Desde PowerShell:

```powershell
Set-Location C:\dev\kanban\sonarqube
.\start-sonarqube.ps1
.\status-sonarqube.ps1
Start-Process http://localhost:9000
```

El primer arranque puede tardar uno o varios minutos. La API debe mostrar
`{"status":"UP"}` y el navegador debe mostrar la pantalla de login.

Credenciales iniciales de esta instalación: `admin` / `admin`. SonarQube
obligará a cambiar la contraseña en el primer acceso. No reutilizar la
contraseña de PostgreSQL ni incluirla en archivos del repositorio.

Para detener sólo SonarQube, conservando resultados y proyectos:

```powershell
Set-Location C:\dev\kanban\sonarqube
.\stop-sonarqube.ps1
```

No usar `docker compose down -v`. No ejecutar comandos Compose desde la raíz
de Kanban para administrar SonarQube.

## Token y análisis

1. Accede a `http://localhost:9000`.
2. Cambia la contraseña inicial.
3. Abre tu usuario → **My Account** → **Security**.
4. Crea un token, por ejemplo `kanban-local-analysis`, y cópialo una sola vez.
5. En una sesión PowerShell, sin escribirlo en ningún archivo:

```powershell
$env:SONAR_TOKEN = '<pegar-el-token-aqui>'
```

El valor vive sólo en esa sesión. Cierra la terminal al terminar o elimínalo
con:

```powershell
Remove-Item Env:\SONAR_TOKEN
```

Analizar cada proyecto por separado:

```powershell
Set-Location C:\dev\kanban\sonarqube
.\analyze-backend.ps1
.\analyze-frontend.ps1
```

El backend compila producción y tests con `clean package -DskipTests` y después
ejecuta el análisis Sonar en un paso independiente. Así los tests se compilan
para que Sonar pueda analizarlos, pero no se ejecutan durante el análisis. Las
pruebas se ejecutan aparte, con `./mvnw test`: desde la
[ADR-003](../docs/ADR-003-testcontainers-y-ci.md) arrancan su propio PostgreSQL
efímero con Testcontainers (basta con Docker en marcha) y ya no usan la base
`kanban_test`. El análisis no importa cobertura (no hay JaCoCo configurado). El
frontend usa el
escáner oficial `@sonar/scan@5.1.0`
con `npx`, sin dependencia permanente en `package.json`. Node 24 cumple el
requisito de este escáner (Node >=22.12.0). TypeScript 6.0.2 está dentro del
ecosistema actual del escáner; no se cambia Angular, Node ni TypeScript.

Para analizar ambos:

```powershell
Set-Location C:\dev\kanban\sonarqube
.\analyze-all.ps1
```

Si la directiva de ejecución de PowerShell no permite scripts sin firmar
(`AllSigned`), se pueden lanzar las mismas órdenes a mano, en una sesión con
`$env:SONAR_TOKEN` definido:

```powershell
Set-Location C:\dev\kanban\backend
.\mvnw.cmd -B clean package -DskipTests
.\mvnw.cmd -B org.sonarsource.scanner.maven:sonar-maven-plugin:5.8.0.7211:sonar '-Dsonar.projectKey=kanban-backend' '-Dsonar.projectName=kanban-backend' '-Dsonar.host.url=http://localhost:9000'
Set-Location C:\dev\kanban\frontend
npx --yes @sonar/scan@5.1.0
```

Cada análisis puede tardar y queda encolado como background task. En la
interfaz abre **Projects**, selecciona `kanban-backend` o `kanban-frontend` y
consulta **Issues**, **Measures**, **Security** y **Activity**. Para repetirlo,
ejecuta de nuevo el script correspondiente después de cambiar código.

## Exportar resultados del backend

El script `export-sonar-backend.ps1` consulta SonarQube y exporta las métricas,
el estado del Quality Gate y las incidencias del proyecto `kanban-backend`. Debe
ejecutarse desde una sesión de PowerShell con SonarQube local disponible en
`http://localhost:9000` y con un token definido en `SONAR_TOKEN`:

```powershell
Set-Location C:\dev\kanban\sonarqube
$env:SONAR_TOKEN = '<pegar-el-token-aqui>'
.\export-sonar-backend.ps1
```

El token debe tener permisos para consultar el estado del sistema, las
incidencias, las métricas y el estado del Quality Gate del proyecto; como
mínimo, debe disponer de permiso **Browse** sobre `kanban-backend`, además de
los permisos que requiera la versión local de SonarQube para esos endpoints.
El script no guarda el token en archivos.

Genera los siguientes archivos dentro de `sonarqube/reports/`:

- `sonar-backend-report.json`, con el resumen, métricas, Quality Gate e
  incidencias exportadas.
- `sonar-backend-issues.csv`, con las incidencias en formato tabular.

Estos informes son artefactos locales generados a partir del estado de
SonarQube y no deben versionarse.

## Alcance y persistencia

El frontend excluye únicamente dependencias, `dist`, caché Angular, source
maps y los tests de la colección de producción; los tests se analizan mediante
`sonar.tests` y `sonar.test.inclusions`. El backend no añade exclusiones de
paquetes de producción; Maven omite sus artefactos generados por sus valores
predeterminados.

Los volúmenes son `kanban_sonarqube_data`, `kanban_sonarqube_extensions`,
`kanban_sonarqube_logs` y `kanban_sonarqube_temp`. No comparten nada con
Kanban/PostgreSQL. SonarQube Community Build con H2 es apropiado para esta
evaluación local; para un despliegue de producción o alta concurrencia se debe
usar un PostgreSQL independiente, nunca el de Kanban.

## Diagnóstico

```powershell
Set-Location C:\dev\kanban\sonarqube
.\status-sonarqube.ps1
docker compose logs --tail=200 sonarqube
docker compose ps
```

Si el estado no llega a `UP`, no ejecutes los análisis: revisa primero los
logs y la memoria asignada a Docker Desktop. Los parámetros observados de
WSL2 ya cumplen el requisito `vm.max_map_count`; no se han modificado.