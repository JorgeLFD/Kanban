# Kanban — Alternativa propia a KanbanFlow

Aplicacion web de gestion Kanban para equipos de 5-15 personas.  
Stack: Angular 22 + Spring Boot 4.1 + PostgreSQL. Arquitectura: monolito modular.

---

## Prerrequisitos

| Herramienta       | Version requerida          | Notas                              |
|-------------------|----------------------------|------------------------------------|
| Java              | 25.0.5.0.3                 | `C:\dev\tools\jdk-25`              |
| Maven             | via Maven Wrapper (mvnw)   | No se necesita Maven global        |
| Node.js           | 24.22.1                    | Ya instalado en el sistema         |
| npm               | 11.19.0                    | Ya instalado en el sistema         |
| Angular CLI       | 22.x (local al proyecto)   | Instalado en `frontend/`           |
| Docker            | 29.8.0+                    | Necesario para PostgreSQL          |
| Docker Compose    | v5.5.1+                    | Incluido en Docker Desktop         |
| Git               | 2.43+                      |                                    |

---

## Configuracion del entorno de desarrollo

### 1. Activar el entorno Java 25 (necesario en cada sesion de terminal)

Este proyecto usa Java 25, pero el sistema tiene Java 8 como predeterminado.
Para activar Java 25 solo en la sesion actual de PowerShell:

```powershell
. .\dev-env.ps1
```

> **El punto inicial (`. `) es obligatorio.** Sin el, el script se ejecuta en
> un proceso hijo y las variables no afectan a tu sesion actual.

Verificacion: tras ejecutar el script deberas ver `java version "25.0.5.0.3"`.

### 2. VS Code

Abre la carpeta `C:\dev\kanban` como workspace en VS Code.  
La extension Java (Red Hat) usara automaticamente el JDK 25 gracias a `.vscode/settings.json`.  
Si el servidor de lenguaje no lo reconoce al abrir por primera vez: `Ctrl+Shift+P` → `Java: Reload Projects`.

**Nota importante:** `.vscode/settings.json` contiene rutas absolutas de esta maquina y
**no esta versionado en Git**. Si configuras el proyecto en otra maquina, crea tu propio
`settings.json` local apuntando al JDK correspondiente. Usa este README como referencia.

### 3. Extensiones recomendadas de VS Code

Al abrir el workspace, VS Code sugerira instalar las extensiones de `.vscode/extensions.json`.  
Extensiones incluidas:
- `vscjava.vscode-java-pack` — soporte completo de Java
- `vscjava.vscode-maven` — integracion con Maven
- `vmware.vscode-spring-boot` — soporte Spring Boot
- `angular.ng-template` — soporte Angular
- `dbaeumer.vscode-eslint` — linting TypeScript
- `esbenp.prettier-vscode` — formateo de codigo
- `ms-azuretools.vscode-docker` — gestion de contenedores

### 4. Herramientas de desarrollo y calidad

El proyecto utiliza dos niveles complementarios de análisis de calidad:

- **SonarQube for IDE en VS Code:** análisis durante el desarrollo y detección temprana de problemas en los archivos que se están editando.
- **SonarQube Community local en Docker:** análisis completos del backend y del frontend, revisión global de incidencias, medidas y **Quality Gate**. No es una dependencia de ejecución de Kanban ni un servicio necesario para desplegar la aplicación.

La configuración y los scripts del análisis están en [`sonarqube/`](sonarqube/), con las instrucciones operativas detalladas en [`sonarqube/README.md`](sonarqube/README.md). Los proyectos analizados son:

- `kanban-backend`, mediante el plugin Maven de SonarQube y [`sonarqube/analyze-backend.ps1`](sonarqube/analyze-backend.ps1).
- `kanban-frontend`, mediante el escáner oficial y [`sonarqube/analyze-frontend.ps1`](sonarqube/analyze-frontend.ps1), con propiedades en `frontend/sonar-project.properties`.

Para analizar ambos proyectos se puede utilizar [`sonarqube/analyze-all.ps1`](sonarqube/analyze-all.ps1). El análisis local complementa la revisión del IDE: no sustituye la revisión técnica ni convierte todos los avisos en cambios obligatorios.

#### Convención de calidad y revisión

El proceso acordado es:

1. Cline implementa cambios acotados.
2. SonarQube for IDE ayuda a revisar el código durante el desarrollo.
3. Se revisan los hallazgos y se distingue entre bugs, vulnerabilidades y code smells.
4. Se corrigen los problemas reales.
5. Los avisos justificados se documentan y se aceptan conscientemente.
6. Se ejecutan las pruebas adecuadas.
7. SonarQube local permite realizar la revisión global.

El principio del proyecto es no modificar buen código ni introducir abstracciones innecesarias únicamente para reducir el número de avisos. La calidad, la seguridad, la claridad y la mantenibilidad prevalecen sobre cerrar mecánicamente todas las reglas. Las decisiones de deuda técnica y las excepciones aceptadas se registran en [`docs/TECHNICAL_BACKLOG.md`](docs/TECHNICAL_BACKLOG.md).

---

## Levantar el entorno de desarrollo

### 1. Configurar credenciales locales

```powershell
# Desde la raiz del proyecto, copia el ejemplo y edita los valores:
copy .env.example .env
# Edita .env con tus credenciales de desarrollo (nunca versiones .env)
```

En el primer arranque, si no existe ningun administrador, define tambien
`ADMIN_EMAIL` con un correo valido y unico. Las variables del administrador
inicial son:

```text
ADMIN_USERNAME
ADMIN_PASSWORD
ADMIN_EMAIL
ADMIN_DISPLAY_NAME (opcional)
```

Si falta `ADMIN_EMAIL` o no es valido, el backend detiene el arranque para
evitar una instalacion nueva sin administrador.

### 2. Levantar PostgreSQL

```powershell
# Desde la raiz del proyecto (donde esta compose.yaml):
docker compose up -d

# Verificar que esta healthy:
docker ps --filter name=kanban-postgres
```

Conexion local: `localhost:5432`, base de datos: `kanban`, usuario: `kanban`.

### 3. Arrancar el backend (Spring Boot)

```powershell
# PowerShell externo — activa Java 25 y define las variables de conexion:
. .\dev-env.ps1
$env:DB_HOST='localhost'; $env:DB_PORT='5432'; $env:DB_NAME='kanban'
$env:DB_USER='kanban'; $env:DB_PASSWORD='tu_contrasena_local'
cd backend
.\mvnw.cmd spring-boot:run
```

> **Nota:** `dev-env.ps1` activa Java 25 pero no carga las variables de conexion.
> `DB_PASSWORD` debe definirse manualmente en la sesion. Docker Compose lee `.env`
> para levantar PostgreSQL, pero ese archivo no lo hereda el proceso Java de Maven.

API disponible en: `http://localhost:8080`  
Salud: `http://localhost:8080/actuator/health`

### 4. Arrancar el frontend (Angular)

```powershell
# En una terminal separada (no necesita Java 25):
cd frontend
npm install
npm start
```

Aplicacion disponible en: `http://localhost:4200`

> El backend debe estar corriendo para que la pantalla inicial muestre
> el estado de conexion. El proxy de desarrollo redirige `/actuator/**`
> a `http://localhost:8080` automaticamente.

Ver [frontend/README.md](frontend/README.md) para documentacion especifica del frontend.

---

## Ejecutar los tests del backend

```powershell
# Requiere PostgreSQL corriendo (docker compose up -d)
# Desde PowerShell externo: activa Java 25 y define las variables de conexion:
. .\dev-env.ps1
$env:DB_HOST='localhost'; $env:DB_PORT='5432'; $env:DB_NAME='kanban'
$env:DB_USER='kanban'; $env:DB_PASSWORD='tu_contrasena_local'
cd backend
.\mvnw.cmd clean test
```

> **Nota:** `dev-env.ps1` activa Java 25 pero no carga las variables de conexion a la base
> de datos. Estas deben definirse manualmente en la sesion o mediante la terminal integrada
> de VS Code (que tiene `JAVA_HOME` preconfigurado pero tampoco carga `.env` automaticamente).
> Docker Compose si lee `.env` para levantar PostgreSQL, pero ese archivo no lo hereda
> el proceso Java ejecutado con Maven.

---

## Detener los servicios

```powershell
# Detener PostgreSQL (conserva los datos en el volumen):
docker compose stop

# Detener y eliminar contenedores (conserva el volumen con datos):
docker compose down

# NUNCA ejecutar esto en desarrollo (elimina todos los datos):
# docker compose down -v
```

---

## Estructura del repositorio

```
kanban/
├── backend/              # Proyecto Spring Boot (Maven)
│   ├── src/
│   ├── .mvn/wrapper/     # Maven Wrapper
│   ├── mvnw.cmd          # Maven Wrapper para Windows
│   └── pom.xml
├── frontend/             # Proyecto Angular 22
│   ├── src/app/
│   │   ├── core/services/    # Servicios HTTP
│   │   └── features/home/    # Pantalla inicial
│   ├── proxy.conf.json       # Proxy de desarrollo hacia backend
│   └── package.json
├── .vscode/
│   ├── extensions.json   # Extensiones recomendadas (versionado)
│   └── settings.json     # Rutas locales de maquina (NO versionado)
├── docs/
│   ├── PROJECT_STATUS.md     # Estado actual y siguiente trabajo
│   └── TECHNICAL_BACKLOG.md  # Decisiones tecnicas pendientes
├── .clinerules/
│   └── project-continuity.md # Instrucciones de continuidad para Cline
├── compose.yaml          # PostgreSQL para desarrollo
├── .env.example          # Plantilla de variables de entorno (versionado)
├── .env                  # Credenciales locales (NO versionado)
├── dev-env.ps1           # Activa Java 25 en la sesion PowerShell actual
├── .gitignore
└── README.md
```

---

## Archivos versionados vs locales

| Archivo | Versionado | Motivo |
|---|---|---|
| `.env.example` | ✅ Si | Documenta las variables necesarias sin secretos |
| `.env` | ❌ No | Contiene credenciales reales |
| `.vscode/extensions.json` | ✅ Si | IDs de extensiones, sin rutas locales |
| `.vscode/settings.json` | ❌ No | Contiene rutas absolutas de esta maquina |

---

## Restricciones del entorno

Este ordenador comparte entorno con el proyecto corporativo DGPE, que usa Java 8.

- **No modificar** `JAVA_HOME` ni `PATH` globales del sistema.
- **No modificar** la instalacion global de Node.js, npm ni Angular CLI.
- `dev-env.ps1` activa Java 25 solo en la sesion actual de PowerShell.
- `.vscode/settings.json` configura Java 25 solo para este workspace de VS Code.
- Fuera de este workspace y de las sesiones activadas con el script, Java 8 sigue siendo el predeterminado.

---

## Hitos completados

- [x] **Hito 0a**: Entorno de desarrollo configurado y verificado
- [x] **Hito 0b**: Backend Spring Boot 4.1.2 + PostgreSQL + Flyway funcionando end-to-end
- [x] **Hito 0c**: Repositorio Git inicializado, identidad local configurada, primer commit
- [x] **Hito 0d**: Repositorio publicado en GitHub y primer push realizado
- [x] **Hito 0e**: Esqueleto Angular creado y conexion con el backend verificada end-to-end
- [x] **Hito 1a**: Backend de autenticacion con Spring Security (login/logout/sesion/CSRF)
- [ ] Hito 1b: Interfaz Angular de login/logout
- [ ] Hito 2: Gestion de usuarios (admin)
- [ ] Hito 3: Tableros y columnas
- [ ] Hito 4: Tareas
- [ ] Hito 5: Drag & drop
- [ ] Hito 6: Swimlanes y limites WIP
- [ ] Hito 7: Historial de cambios
- [ ] Hito 8: Colaboracion en tiempo real (WebSocket)
- [ ] Hito 9: Busqueda y filtros
- [ ] Hito 10: Informes y exportacion CSV

---

## Backlog tecnico

Decisiones pendientes, limitaciones conocidas y mejoras identificadas durante el desarrollo:
[`docs/TECHNICAL_BACKLOG.md`](docs/TECHNICAL_BACKLOG.md)

## Estado actual del desarrollo

Consulta [`docs/PROJECT_STATUS.md`](docs/PROJECT_STATUS.md) para conocer el estado actual, la validación registrada, los cambios locales que deben preservarse y el siguiente trabajo recomendado. Las instrucciones permanentes para mantener ese registro están en [`.clinerules/project-continuity.md`](.clinerules/project-continuity.md).
