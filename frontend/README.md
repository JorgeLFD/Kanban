# kanban-frontend

Frontend del proyecto Kanban. Aplicacion Angular 22 que consume la API REST del backend Spring Boot.

Para instrucciones de arranque general, preparacion del entorno y gestion de servicios,
consulta el [README principal](../README.md).

---

## Tecnologias

| Tecnologia | Version | Funcion |
|---|---|---|
| Angular | 22.2.0 | Framework frontend |
| Angular CLI | 22.2.5 | Herramienta de desarrollo (local al proyecto) |
| TypeScript | ~6.0.2 | Lenguaje |
| RxJS | ~7.8.0 | Programacion reactiva |
| Vitest | 5.x (via Angular) | Tests unitarios |
| SCSS | — | Estilos |
| Node.js | 24.22.1 | Entorno de ejecucion |
| npm | 11.19.0 | Gestor de paquetes |

---

## Requisitos previos

- Node.js 24.22.1
- npm 11.19.0
- Backend Spring Boot corriendo en `http://localhost:8080` (para la comprobacion de conexion)

No es necesario instalar Angular CLI globalmente. El proyecto usa el CLI local incluido en `node_modules`.

---

## Instalacion de dependencias

```powershell
cd C:\dev\kanban\frontend
npm install
```

---

## Arrancar el servidor de desarrollo

```powershell
cd C:\dev\kanban\frontend
npm start
```

Aplicacion disponible en: `http://localhost:4200`

El servidor de desarrollo incluye recarga automatica al guardar cambios.

> El backend Spring Boot debe estar corriendo para que la pantalla de inicio
> muestre el estado de conexion. Sin backend, mostrara el estado de error.

---

## Compilar para produccion

```powershell
cd C:\dev\kanban\frontend
npm run build
```

Los archivos compilados se generan en `dist/frontend/`.

---

## Ejecutar los tests

Angular 22 usa Vitest como test runner:

```powershell
cd C:\dev\kanban\frontend
npm test -- --watch=false
```

Para modo watch (re-ejecuta al guardar):

```powershell
npm test
```

---

## Proxy de desarrollo hacia Spring Boot

Durante el desarrollo, las peticiones HTTP a `/actuator/**` se redirigen
automaticamente al backend en `http://localhost:8080`.

Esto evita problemas de CORS al tener frontend y backend en puertos distintos.

Configuracion en `proxy.conf.json`:

```json
{
  "/actuator": {
    "target": "http://localhost:8080",
    "secure": false,
    "logLevel": "info",
    "changeOrigin": true
  }
}
```

El proxy esta conectado automaticamente a `ng serve` mediante la configuracion
en `angular.json` (`options.proxyConfig`).

En los componentes y servicios, las URLs son **relativas**:

```typescript
// Correcto — funciona a traves del proxy:
this.http.get('/actuator/health')

// Incorrecto — nunca usar URLs absolutas del backend en el codigo:
// this.http.get('http://localhost:8080/actuator/health')
```

---

## Estructura de directorios

```
frontend/
├── src/
│   ├── app/
│   │   ├── core/
│   │   │   └── services/
│   │   │       └── health.service.ts    # Servicio HTTP para el endpoint de salud
│   │   ├── shared/                      # Componentes reutilizables (pendiente)
│   │   ├── features/
│   │   │   └── home/
│   │   │       ├── home.ts              # Componente de la pantalla inicial
│   │   │       ├── home.html
│   │   │       └── home.scss
│   │   ├── app.config.ts                # Configuracion principal (providers)
│   │   ├── app.routes.ts                # Definicion de rutas
│   │   ├── app.ts                       # Componente raiz
│   │   ├── app.html
│   │   └── app.scss
│   ├── styles.scss                      # Estilos globales
│   └── index.html
├── public/
│   └── favicon.ico
├── proxy.conf.json                      # Proxy de desarrollo hacia Spring Boot
├── angular.json                         # Configuracion del proyecto Angular
├── package.json
├── tsconfig.json
└── README.md
```

### Convencion de organizacion

- **`core/`**: servicios singleton y funcionalidades transversales (HttpClient, autenticacion, etc.).
- **`shared/`**: componentes, pipes y directivas reutilizables entre features.
- **`features/`**: funcionalidades agrupadas por dominio (home, boards, tasks, etc.).

---

## Archivos importantes

| Archivo | Funcion |
|---|---|
| `app.config.ts` | Configura los providers globales: Router, HttpClient |
| `app.routes.ts` | Define las rutas de la aplicacion |
| `proxy.conf.json` | Redirige peticiones `/actuator/**` al backend durante desarrollo |
| `angular.json` | Configuracion del builder y del servidor de desarrollo |
