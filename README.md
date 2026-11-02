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

---

## Levantar el entorno de desarrollo

### 1. Configurar credenciales locales

```powershell
# Desde la raiz del proyecto, copia el ejemplo y edita los valores:
copy .env.example .env
# Edita .env con tus credenciales de desarrollo (nunca versiones .env)
```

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
# Opcion A — terminal integrada de VS Code (Java 25 ya activo):
cd backend
.\mvnw.cmd spring-boot:run

# Opcion B — PowerShell externo (activar Java 25 primero):
. .\dev-env.ps1
cd backend
.\mvnw.cmd spring-boot:run
```

API disponible en: `http://localhost:8080`  
Salud: `http://localhost:8080/actuator/health`

### 4. Frontend (Angular) — pendiente Hito 1

```powershell
cd frontend
npm install
npx ng serve
```

Aplicacion disponible en: `http://localhost:4200`

---

## Ejecutar los tests del backend

```powershell
# Requiere PostgreSQL corriendo (docker compose up -d)
# Las variables de entorno deben estar activas (dev-env.ps1 o terminal VS Code)
cd backend
.\mvnw.cmd clean test
```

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
├── frontend/             # Proyecto Angular (pendiente)
├── .vscode/
│   ├── extensions.json   # Extensiones recomendadas (versionado)
│   └── settings.json     # Rutas locales de maquina (NO versionado)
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
- [ ] Hito 1: Autenticacion (login/logout con sesion)
- [ ] Hito 2: Gestion de usuarios
- [ ] Hito 3: Tableros y columnas
- [ ] Hito 4: Tareas
- [ ] Hito 5: Drag & drop
- [ ] Hito 6: Swimlanes y limites WIP
- [ ] Hito 7: Historial de cambios
- [ ] Hito 8: Colaboracion en tiempo real (WebSocket)
- [ ] Hito 9: Busqueda y filtros
- [ ] Hito 10: Informes y exportacion CSV
