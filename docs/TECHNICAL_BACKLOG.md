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

**Alternativas a evaluar cuando se implemente la gestión de usuarios (Hito futuro de administración de usuarios):**

1. **Comprobación en cada petición:** implementar un filtro o interceptor que compruebe `active=true` en cada petición autenticada consultando la base de datos. Simple pero añade una consulta por petición.
2. **Invalidación explícita:** cuando el administrador desactive un usuario, invalidar su sesión activa buscándola en el registro de sesiones del servidor.
3. **Spring Session con almacenamiento en PostgreSQL:** permite gestionar sesiones de forma centralizada e invalidarlas por usuario. Introduce una dependencia adicional; evaluar si el equipo y el despliegue lo justifican.

**Archivos afectados:**
- `backend/src/main/java/com/kanban/auth/service/KanbanUserDetailsService.java`
- Posiblemente un nuevo filtro o `HandlerInterceptor`

**Acción:** No adoptar todavía Spring Session ni introducir complejidad innecesaria. Elegir la solución más adecuada al diseñar la gestión de usuarios.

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
