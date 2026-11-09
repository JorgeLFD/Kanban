# Backlog técnico — Kanban

Este documento recoge decisiones técnicas pendientes, limitaciones conocidas y mejoras identificadas durante el desarrollo que no deben abordarse en el hito actual pero que no deben perderse.

Cada entrada incluye: identificador, prioridad, estado y contexto suficiente para retomarla sin perder información.

---

## Arquitectura funcional — Decisiones aprobadas

### ARCH-001 — Separación entre roles globales y permisos por tablero

**Estado:** Decisión aprobada. No implementar permisos por tablero hasta el hito correspondiente.
**Aprobado en:** Hito 1c

Los roles globales `ADMIN` y `USER` se usan exclusivamente para funciones de administración general. **No determinan los permisos dentro de un tablero.** Cualquier usuario autenticado podrá crear tableros. El creador será el propietario. El administrador global no es automáticamente propietario de todos los tableros.

---

### ARCH-002 — Modelo de permisos por tablero (diseño aprobado, implementación aplazada)

**Estado:** Diseño aprobado. Implementar en el hito de tableros.
**Aprobado en:** Hito 1c

Perfiles iniciales (plantillas): `READER`, `BASIC`, `COLLABORATOR`, `CUSTOM`. Los permisos efectivos se almacenan de forma independiente del perfil usado como plantilla. Grupos de permisos: Tareas, Configuración, Colaboración, Administración. El backend siempre comprueba permisos.

---

### ARCH-003 — Sin entidad Team/Workspace en el MVP

**Estado:** Decisión aprobada.
**Aprobado en:** Hito 1c

No se implementará una entidad `Team` ni `Workspace`. La colaboración se organiza directamente por tablero.

---

### ARCH-004 — Recuperación de contraseña por correo electrónico

**Estado:** Diseño aprobado. Implementar cuando se integre el servicio de correo.
**Aprobado en:** Hito 1c

Mismo mecanismo que el token de invitación (SEC-003): token aleatorio seguro, hash almacenado, caducidad 24h, uso único. El envío real de correos queda fuera del MVP.

---

## Seguridad

### SEC-001 — Configuración segura de cookies en producción

**Prioridad:** Alta
**Estado:** Pendiente
**Identificado en:** Hito 1a — Auditoría de seguridad

**Contexto:**
Actualmente el proyecto solo se ejecuta en local (HTTP). Las cookies de sesión y CSRF funcionan correctamente en este contexto, pero antes de desplegar en producción es obligatorio revisar y configurar:

- `HttpOnly=true` en la cookie de sesión (ya es el valor por defecto en Spring, pero debe verificarse explícitamente).
- `Secure=true` en producción: la cookie solo se envía por HTTPS. Activarlo en local rompe el flujo de desarrollo.
- Política `SameSite`: elegir entre `Strict`, `Lax` o `None` según la arquitectura definitiva de despliegue (mismo dominio, subdominios separados, CDN, etc.).
- Compatibilidad de la configuración de sesión con HTTPS y con el proxy inverso que se utilice en producción.
- Verificar que la protección CSRF sigue funcionando correctamente con la configuración de cookies definitiva.

**Archivos afectados:**
- `backend/src/main/resources/application.yml` — añadir `server.servlet.session.cookie.*`
- `backend/src/main/java/com/kanban/config/SecurityConfig.java` — revisar configuración CSRF

**Acción:** No implementar todavía. Resolver durante el diseño del entorno de producción y el Hito de despliegue.

---

### SEC-002 — Invalidación de sesiones de usuarios desactivados

**Prioridad:** Media
**Estado:** Parcialmente implementado en Hito 1c.
**Identificado en:** Hito 1a — Auditoría de seguridad

**Contexto:**
Con sesiones HTTP de servidor, si un administrador desactiva una cuenta con sesión activa, esa sesión sigue siendo válida hasta que expire o el usuario haga logout.

**Decisión adoptada en Hito 1c:**
Se implementó la comprobación en cada petición: `KanbanUserDetailsService.loadUserByUsername()` consulta la BD en cada petición autenticada. Spring Security refresca el `UserDetails` por sesión, por lo que un usuario desactivado será rechazado en la siguiente petición tras la desactivación.

**Limitación conocida:** La ventana de vulnerabilidad depende del ciclo de refresco de sesión. Para invalidación inmediata en producción con múltiples instancias, evaluar Spring Session con PostgreSQL.

**Acción pendiente:** Evaluar Spring Session cuando se diseñe el entorno de producción.

---

### SEC-003 — Token de invitación para establecimiento de contraseña inicial

**Prioridad:** Alta
**Estado:** Implementado en Hito 1c.
**Identificado en:** Hito 1c — Gestión de usuarios

**Mecanismo:**
- El administrador crea un usuario. El sistema genera un token aleatorio (32 bytes, `SecureRandom`, Base64 URL-safe).
- Solo se almacena el hash BCrypt del token (`invitation_token_hash`).
- El token tiene caducidad (`invitation_token_expires_at`, 72h por defecto).
- Uso único: se invalida tras el primer uso.
- Endpoint `POST /api/auth/set-password` acepta token + nueva contraseña.
- El token en texto plano **nunca se registra en logs**.
- Durante el MVP: el administrador copia el token de la respuesta `201 Created` y lo entrega al usuario por un canal seguro fuera de banda.
- Este mismo mecanismo se reutilizará para la recuperación de contraseña (ARCH-004) cuando se integre el correo electrónico.

---

## Entorno de desarrollo

### DEV-001 — Configuración local flexible de puertos para backend y frontend

**Prioridad:** Baja
**Estado:** Pendiente
**Identificado en:** Hito 1b — Revisión correctiva de CSRF

**Contexto:**
El puerto predeterminado del backend es 8080, pero puede estar ocupado por contenedores Docker u otros servicios del entorno local (por ejemplo, túneles SSH de PuTTY hacia entornos corporativos). Los puertos 8080 y 8082 han estado ocupados simultáneamente durante el desarrollo del Hito 1b, lo que ha obligado a ejecutar el backend temporalmente en puertos alternativos (8083) y a adaptar manualmente `proxy.conf.json` para que Angular apunte al puerto efectivo.

Actualmente `proxy.conf.json` tiene `localhost:8080` como valor predeterminado versionado, que es correcto. El problema es que no existe un mecanismo documentado ni automatizado para sobrescribir este valor localmente sin modificar el archivo versionado.

**Mejora propuesta:**
Estudiar una solución que permita configurar independientemente y de forma local:
- El puerto de ejecución del backend (propiedad `server.port` de Spring Boot).
- El puerto de destino del proxy de Angular (`proxy.conf.json`).

Opciones a evaluar:
1. **Variable de entorno para Spring Boot:** `SERVER_PORT=8083 ./mvnw spring-boot:run`. Ya funciona hoy, no requiere cambios.
2. **Proxy local no versionado:** crear `proxy.conf.local.json` con el puerto efectivo y añadirlo a `.gitignore`. Configurar `angular.json` para que use el archivo local si existe, o el predeterminado si no.
3. **Script `dev-env.ps1` ampliado:** que acepte el puerto como parámetro y exporte `BACKEND_PORT`, y que el proxy lo lea dinámicamente.

**Criterios de la solución:**
- Mantener 8080 como puerto predeterminado versionado.
- No detener ni modificar servicios de otros proyectos para liberar puertos.
- Evitar cambios manuales repetitivos en archivos versionados.
- Mantener la configuración local fuera de Git cuando corresponda.
- Documentar cómo configurar ambos puertos.

**Archivos afectados:**
- `frontend/proxy.conf.json` — valor predeterminado versionado (no modificar)
- `frontend/angular.json` — posible soporte para archivo de proxy alternativo
- `backend/src/main/resources/application.yml` — `server.port` predeterminado
- `dev-env.ps1` — posible extensión con parámetro de puerto

**Acción:** No implementar ahora. Retomar cuando el conflicto de puertos se convierta en un problema recurrente o cuando se diseñe el entorno de desarrollo compartido para el equipo.
