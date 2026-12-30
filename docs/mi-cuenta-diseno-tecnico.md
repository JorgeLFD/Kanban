# «Mi cuenta» — diseño técnico

- **Estado:** 30/12/2026, Claude. Desarrolla la [especificación aprobada](mi-cuenta-especificacion.md) (P1 a P7).

## 1. Base de datos

`V11__user_preferences.sql`: `app_user.show_move_arrows BOOLEAN NOT NULL DEFAULT FALSE`. Los usuarios existentes quedan con la opción apagada. Una columna por opción (no un JSON), para que cada una tenga su tipo y su valor por defecto en la base; la siguiente opción es otra columna.

## 2. Servidor

| Endpoint | Quién | Cuerpo | Respuesta |
|---|---|---|---|
| `GET /api/auth/me`, `POST /api/auth/login` | (sin cambios) | — | `UserResponse` + `preferences: { showMoveArrows }` |
| `PUT /api/users/me` | cualquiera con sesión | `{ displayName }` (obligatorio, ≤ 100, se recortan los espacios) | 200 `UserResponse` |
| `PUT /api/users/me/preferences` | solo `USER` (el ADMIN, 403: no mueve tareas, P2) | `{ showMoveArrows }` (obligatorio) | 200 `UserResponse` |
| `POST /api/users/me/password` | cualquiera con sesión | (sin cambios) | 204; **cierra las demás sesiones** (P4) |

- El usuario siempre sale de la sesión (`@AuthenticationPrincipal`); no hay ningún id en la ruta ni en el cuerpo, así que no se puede tocar a otro. Un `id`, `username` o `role` en el cuerpo se ignora.
- **Cerrar las demás sesiones.** `UserService.changePassword` recibe el id de la sesión actual y marca como caducadas en el `SessionRegistry` todas las del usuario menos esa. Hoy esa marca no la hace cumplir nadie (al desactivar funciona porque `ActiveUserFilter` mira si la cuenta está activa). Por eso `ActiveUserFilter` pasa a rechazar también una sesión marcada como caducada: la invalida y responde 401 `AUTHENTICATION_REQUIRED`. Así funciona también en la desactivación, que ya marcaba las sesiones.
- **WebSocket:** una conexión ya abierta desde otra sesión no se corta en el momento. La siguiente lectura de esa pantalla (al llegar un aviso o al reconectar) recibe 401 y la pantalla vuelve al acceso, igual que hoy al desactivar una cuenta. Basta para el criterio 13.
- Los demás ven el nombre nuevo al releer (lista de miembros); no hay aviso en tiempo real (spec §2.2).

## 3. Pantalla

- **Barra superior global** en `App`, visible solo con sesión: a la derecha, `UserMenuComponent` (botón con el nombre y menú de `@angular/cdk/menu`, con teclado y foco): «Mi cuenta», «Administrar usuarios» (solo ADMIN) y «Cerrar sesión». Sustituye al bloque de nombre, rol, enlace y botón de la página de inicio. Una sola pieza para todas las pantallas con sesión (P3).
- **`/account`** (`AccountComponent`, con `authGuard`), tres apartados con su propio botón y su propio mensaje:
  1. Nombre visible: al guardar, `AuthService` recibe el usuario nuevo y la barra lo muestra al momento.
  2. Contraseña: actual, nueva y repetida (validador de coincidencia, P5; mínimo 8). `WRONG_CURRENT_PASSWORD` se muestra junto al campo de la actual.
  3. Opciones de la interfaz (solo `USER`, P2): casilla «Mostrar flechas para mover tareas», que se guarda al marcarla; si falla, vuelve a su valor y lo dice.
- **Flechas:** en `board-page`, `showMoveArrows = canMoveTasks() && user.preferences.showMoveArrows`. `hasTaskActions` usa esa señal en lugar de `canMoveTasks`. El arrastre no cambia.
- `User` (en `auth.service.ts`) gana `preferences`; `AuthService.setUser(user)` actualiza la señal tras guardar. Llamadas nuevas en `core/services/account.service.ts`.

## 4. Pruebas

- **Servidor**, `MyAccountHttpIntegrationTest` (HTTP sin transacción envolvente, sesiones reales con login): nombre (cambia en la base y en `/me`; vacío, solo espacios y 101 → 400 sin cambios; sin sesión → 401; campos de otro usuario ignorados); ADMIN cambia su nombre; opciones (por defecto apagada, también en una fila insertada sin la columna; encender y apagar, se conserva en un login nuevo; ADMIN → 403); contraseña (otra sesión → 401 después y la actual sigue; entra con la nueva y no con la antigua; con la actual mal → 422 y las otras sesiones siguen; nueva corta → 400).
- **Pantalla:** `user-menu.spec.ts` (opciones por rol, nombre al momento, cerrar sesión), `account.spec.ts` (los tres apartados, errores, no coincidir, ADMIN sin la opción, sin correo), `board-arrows.spec.ts` (sin flechas por defecto, con la opción sí, con la opción pero sin `TASK_MOVE` no, Archivar sigue). Se ajustan las pruebas actuales del tablero que esperan flechas (su usuario de prueba lleva la opción encendida) y las de inicio que buscaban el bloque de usuario.
