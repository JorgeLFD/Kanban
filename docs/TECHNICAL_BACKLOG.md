# Backlog técnico — Kanban

Este documento recoge decisiones técnicas pendientes, limitaciones conocidas y mejoras identificadas durante el desarrollo que no deben abordarse en el hito actual pero que no deben perderse.

Cada entrada incluye: identificador, prioridad, estado y contexto suficiente para retomarla sin perder información.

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
**Estado:** Pendiente
**Identificado en:** Hito 1a — Auditoría de seguridad

**Contexto:**
Con la implementación actual de sesiones HTTP de servidor, si un administrador desactiva la cuenta de un usuario que ya tiene una sesión activa, esa sesión sigue siendo válida hasta que expire o el usuario haga logout manualmente. Spring Security no invalida automáticamente sesiones existentes cuando cambia el estado del usuario en la base de datos.

**Alternativas a evaluar cuando se implemente la gestión de usuarios (Hito 1b o posterior):**

1. **Comprobación en cada petición:** implementar un filtro o interceptor que compruebe `active=true` en cada petición autenticada consultando la base de datos. Simple pero añade una consulta por petición.
2. **Invalidación explícita:** cuando el administrador desactive un usuario, invalidar su sesión activa buscándola en el registro de sesiones del servidor.
3. **Spring Session con almacenamiento en PostgreSQL:** permite gestionar sesiones de forma centralizada e invalidarlas por usuario. Introduce una dependencia adicional; evaluar si el equipo y el despliegue lo justifican.

**Archivos afectados:**
- `backend/src/main/java/com/kanban/auth/service/KanbanUserDetailsService.java`
- Posiblemente un nuevo filtro o `HandlerInterceptor`

**Acción:** No adoptar todavía Spring Session ni introducir complejidad innecesaria. Elegir la solución más adecuada al diseñar la gestión de usuarios.
