# Backlog técnico — Kanban

Este documento recoge decisiones técnicas pendientes, limitaciones conocidas y mejoras identificadas durante el desarrollo que no deben abordarse en el hito actual pero que no deben perderse.

Cada entrada incluye: identificador, prioridad, estado y contexto suficiente para retomarla sin perder información.

---

## Arquitectura funcional — Decisiones aprobadas

### ARCH-001 — Separación entre roles globales y permisos por tablero

**Estado:** Decisión aprobada. No implementar permisos por tablero hasta el hito correspondiente.
**Aprobado en:** Hito 1c

Los roles globales `ADMIN` y `USER` se usan exclusivamente para funciones de administración general. **No determinan los permisos dentro de un tablero.** Cualquier usuario `USER` podrá crear tableros; el `ADMIN` no (v0.4 §2). El creador será el propietario. El administrador global no es automáticamente propietario de todos los tableros. El rol de una cuenta se elige al crearla y no cambia nunca ([`ADR-004`](ADR-004-roles-de-plataforma.md)).

---

### ARCH-002 — Modelo de permisos por tablero (diseño aprobado, implementación aplazada)

**Estado:** Diseño aprobado. Implementar en el hito de tableros.
**Aprobado en:** Hito 1c

Perfiles iniciales (plantillas): `READER`, `BASIC`, `COLLABORATOR`, `CUSTOM`. Detalle funcional aprobado en [`hito-2b-especificacion-funcional-v1.0.md`](hito-2b-especificacion-funcional-v1.0.md). Los permisos efectivos se almacenan de forma independiente del perfil usado como plantilla. Grupos de permisos: Tareas, Configuración, Colaboración, Administración. El backend siempre comprueba permisos.

---

### ARCH-003 — Sin entidad Team/Workspace en el MVP

**Estado:** Decisión aprobada.
**Aprobado en:** Hito 1c

No se implementará una entidad `Team` ni `Workspace`. La colaboración se organiza directamente por tablero.

---

### ARCH-004 — Recuperación de contraseña por correo electrónico

**Estado:** Diseño aprobado. Implementar cuando se integre el servicio de correo.
**Aprobado en:** Hito 1c

Mismo mecanismo que el token de invitación (SEC-003): token aleatorio seguro, hash almacenado, caducidad 24h, uso único. El envío real de correos queda fuera del MVP. Se hará dentro del bloque de correo (`ARCH-005`).

---

### ARCH-005 — Bloque de correo electrónico

**Estado:** Decidido por el PO el 27/11/2026. Pendiente de especificación; va después del Hito 2b.
**Decidido en:** revisión de la especificación del Hito 2b (D1, D6 y D7)

Todo lo que necesita enviar correos se hace junto, en un bloque propio:

- Servicio de envío de correo (proveedor, configuración y secretos; encaja con el despliegue).
- **Registro libre** con correo de confirmación. El alta de usuarios por el administrador **se queda** (ADR-004, decisión del PO del 27/11/2026): como mínimo para crear administradores y otros roles de plataforma futuros, como uno de soporte. Si también sigue sirviendo para crear usuarios normales, y qué pasa con su token de invitación (`SEC-003`), se decide al especificar este bloque.
- **Invitar a un tablero por correo** a quien no tiene cuenta: la persona recibe un enlace, se crea la cuenta y entra en el tablero con el perfil elegido. Las cuentas creadas así se activan solas, sin aprobación del administrador (D7).
- **Recuperación de contraseña** (`ARCH-004`).
- **Cambiar el propio correo** con confirmación en la dirección nueva (ver `ARCH-006`).

### ARCH-006 — «Mi cuenta»: datos propios y opciones de la interfaz

**Estado:** Especificación [`mi-cuenta-especificacion.md`](mi-cuenta-especificacion.md) aprobada por el PO el 30/12/2026. **Implementado y publicado en `master` (PR #17, 30/12/2026), CI en verde.** Las flechas de las tarjetas ya no se ven por defecto. Cambiar el propio correo sigue pendiente, en el bloque de correo (`ARCH-005`).
**Decidido en:** revisión de la unidad 2b-3 (miembros en pantalla)

Cada usuario con sesión tendrá un menú propio con:

- **Cambiar contraseña.** El servidor ya lo permite (`POST /api/users/me/password`); falta la pantalla.
- **Cambiar su nombre visible.** Hoy solo lo cambia el administrador.
- **Cambiar su correo.** Lo normal es confirmarlo con un mensaje a la dirección nueva, así que va con el bloque de correo (`ARCH-005`). Hasta entonces lo sigue cambiando el administrador. Se decidirá al especificar si «Mi cuenta» lo muestra ya como dato de solo lectura.
- **Opciones de la interfaz**, guardadas en el servidor con el usuario para que le sigan en cualquier dispositivo. La primera, de accesibilidad: **«Mostrar flechas para mover tareas»**.

**Flechas de las tarjetas (decisión del PO, 27/11/2026).** Las tarjetas del tablero tienen hoy los botones ← ↑ ↓ → para mover tareas, además del arrastre. El PO decide que:

1. **Por defecto no se muestran**, ni con el ratón ni con el teclado. Las tareas se mueven arrastrando (con ratón, o manteniendo pulsada la tarjeta en pantallas táctiles).
2. Quien las necesite las activa con la opción de accesibilidad «Mostrar flechas para mover tareas», que está **desactivada por defecto**. Con ella activa, las tarjetas las muestran como hasta ahora.
3. **Se quitan en esta unidad, junto con la opción**, no antes: hasta que exista la opción, las flechas siguen visibles para todos, de modo que nunca hay un periodo en que no se pueda mover una tarea sin arrastrar.
4. Consecuencia aceptada por el PO: con la opción por defecto, mover tareas con el teclado o con un lector de pantalla no es posible. Cambia la accesibilidad básica de la especificación v0.4 §11 (anotado allí).
5. Las flechas siguen sujetas al permiso «Mover tareas» (`TASK_MOVE`), como el arrastre: la opción solo decide si se ven, no quién puede usarlas.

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

---

## Calidad y deuda técnica

### QUAL-001 — Excepción aceptada para `java:S1452` en el login

**Regla:** `java:S1452`
**Ubicación:** `backend/src/main/java/com/kanban/auth/controller/AuthController.java`, método `login`
**Estado:** Excepción aceptada. Mantener el código actual.

**Comportamiento actual:** El método utiliza `ResponseEntity<?>` porque el endpoint devuelve `UserResponse` con HTTP 200 cuando el login es correcto y `ErrorResponse` con HTTP 401 cuando las credenciales son inválidas o la cuenta está desactivada.

**Justificación técnica:** Angular espera `UserResponse` en las respuestas satisfactorias y procesa las respuestas de error mediante `HttpErrorResponse`. No existe una abstracción común natural entre ambos DTO. Crear una jerarquía o un DTO envolvente introduciría complejidad sin una mejora real para este contrato. Cambiar a `ResponseEntity<Object>` únicamente para cerrar la regla tampoco aporta una mejora significativa.

**Decisión adoptada:** Aceptar la incidencia y mantener `ResponseEntity<?>`.

**Por qué no se aplica una corrección:** La advertencia afecta a mantenibilidad/tipado, no es una vulnerabilidad de seguridad, y las alternativas consideradas empeorarían la claridad o añadirían complejidad artificial.

**Revisar la decisión si:** El contrato HTTP del login se unifica en un único tipo de respuesta, cambian los DTO o consumidores, o aparece una necesidad real de una jerarquía/envoltorio común.

---

### QUAL-002 — Excepción aceptada para `java:S3330` en la cookie CSRF SPA

**Regla:** `java:S3330` — vulnerabilidad de impacto `LOW` según SonarQube
**Ubicación:** `backend/src/main/java/com/kanban/config/SecurityConfig.java`
**Configuración:** `CookieCsrfTokenRepository.withHttpOnlyFalse()`
**Estado:** Excepción aceptada. Mantener el código actual.

**Comportamiento actual:** La cookie `XSRF-TOKEN` se crea con `HttpOnly=false` para que Angular pueda leerla y enviar su valor en la cabecera `X-XSRF-TOKEN`. El mecanismo utiliza el patrón SPA de Spring Security y coincide con la configuración XSRF nativa de Angular.

**Justificación técnica:** Angular necesita leer la cookie para construir la cabecera CSRF. `XSRF-TOKEN` no contiene el identificador de sesión. La cookie de sesión `JSESSIONID` debe seguir protegida con `HttpOnly`. Activar `HttpOnly=true` sin rediseñar el mecanismo de distribución del token impediría que Angular enviase la cabecera y rompería las peticiones protegidas. No se ha identificado una alternativa más sencilla y segura que justifique cambiar ahora el mecanismo.

**Decisión adoptada:** Aceptar la incidencia y mantener `HttpOnly=false` para `XSRF-TOKEN`.

**Por qué no se aplica una corrección:** `HttpOnly=false` es un requisito del diseño SPA actual, no un atributo que pueda cambiarse de forma aislada sin romper la integración Angular–Spring Security. La configuración está justificada por ese diseño, pero la cookie no debe considerarse inocua ni se eliminan los riesgos de XSS: cualquier código JavaScript que se ejecute bajo el origen de la aplicación puede acceder a una cookie no `HttpOnly`. La protección frente a XSS sigue siendo necesaria.

**Revisar la decisión si:** Se rediseña el mecanismo de distribución del token CSRF, cambia la integración frontend/backend, Angular deja de necesitar leer la cookie, o aparece una alternativa evaluada que mantenga la protección CSRF sin romper el flujo actual.

**Endurecimiento pendiente antes de producción (separado de esta excepción):**

- Verificar HTTPS obligatorio.
- Revisar `Secure` y `SameSite` de las cookies.
- Comprobar los valores efectivos de `Path` y `Domain`.
- Revisar la configuración del reverse proxy y el esquema HTTPS reenviado.
- Verificar que `JSESSIONID` mantiene `HttpOnly`.

Esta revisión de producción no modifica la justificación de `S3330` ni debe confundirse con la aceptación de la incidencia.

---

### QUAL-003 — Incorporar cobertura JaCoCo al análisis SonarQube

**Prioridad:** Media
**Estado:** Pendiente. No implementar en esta tarea documental.

**Contexto:** SonarQube muestra actualmente un 0 % de cobertura del backend porque todavía no se importa un informe JaCoCo. El Quality Gate falla por la condición de cobertura nueva del 80 %, no por bugs ni por nuevas incidencias.

**Tarea pendiente:**

- Incorporar el plugin JaCoCo a la configuración Maven del backend.
- Generar informes de cobertura en formato XML.
- Configurar el análisis SonarQube para importar el informe XML.
- Comprobar que SonarQube muestra la cobertura real de las pruebas.
- Revisar el Quality Gate cuando existan datos reales.

La cobertura debe servir para conocer mejor qué código está probado y detectar carencias relevantes. No se debe perseguir artificialmente el 80 % ni añadir pruebas sin valor solo para satisfacer la condición.

**Nota (UC-02, 25/11/2026):** las pruebas de integración ya no usan la base persistente `kanban_test`: arrancan un PostgreSQL efímero con Testcontainers ([ADR-003](ADR-003-testcontainers-y-ci.md)). JaCoCo puede añadirse sin riesgo para ninguna base de datos.

**Revisar la tarea si:** Cambian el flujo de análisis SonarQube, la estrategia de ejecución de pruebas o el aislamiento/persistencia de la base de datos de integración.
