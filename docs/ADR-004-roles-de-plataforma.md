# ADR-004 — Roles de plataforma: el rol de una cuenta no cambia nunca

- **Estado:** APROBADA por el Product Owner el 27/11/2026 (revisión del diseño técnico del Hito 2b, PO-7 a PO-9).
- **Completa a:** `ARCH-001` del [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md), la especificación [v0.4](hito-2a-especificacion-funcional-v0.4.md) §2 y la del [Hito 2b](hito-2b-especificacion-funcional-v1.0.md) §3.

## Contexto

La aplicación tiene dos roles de plataforma, `ADMIN` y `USER`, y dentro de cada tablero un propietario y unos miembros con permisos. Al revisar el diseño del Hito 2b salió que los dos conceptos se confundían, y que la pantalla de administración permite cambiar el rol de una cuenta ya creada, de `USER` a `ADMIN` y al revés.

## Decisión

1. **Dos papeles que no se mezclan.**
   - **Administrador de la plataforma** (`ADMIN`): lo ve todo, tableros incluidos, pero solo puede leer. No es miembro de ningún tablero, no crea tableros y no gestiona miembros.
   - **Usuario** (`USER`): crea tableros, es su propietario y puede ser miembro de los de otros, con los permisos que le den.
   - El propietario de un tablero es siempre un `USER`. «Administrar un tablero» es cosa del propietario y de los permisos del tablero, nunca del rol de plataforma.
2. **El rol se elige al crear la cuenta y no cambia nunca.** Un `USER` no puede pasar a `ADMIN`, y un `ADMIN` no puede pasar a `USER`. Si un administrador deja de serlo, se desactiva su cuenta y, si hace falta, se le crea otra como usuario.
3. **Origen de los administradores.** Al instalar la aplicación hay uno solo (`AdminInitializer`). Solo un administrador puede crear otros.
4. **El alta de usuarios por el administrador se queda**, también cuando llegue el registro libre (`ARCH-005`). Sirve como mínimo para crear administradores y otros roles de plataforma que puedan aparecer (por ejemplo, de soporte). Si además sigue sirviendo para crear usuarios normales, se decide al especificar `ARCH-005`.
5. **Corrección inmediata.** Cambiar el rol de una cuenta existente es un resto de la primera versión. Se quita antes de seguir con el Hito 2b (hecho el 27/11/2026): el servidor deja de aceptar el campo `role` al editar un usuario, y la pantalla solo deja elegir el rol al crear la cuenta.

## Consecuencias

- Desaparece el caso «usuario miembro de tableros convertido en administrador» y todo lo que arrastraba: qué hacer con sus tableros, con su propiedad y con lo que vio.
- La comprobación del «último administrador activo» al editar deja de hacer falta, porque editar ya no puede quitar el rol. Se mantiene al desactivar.
- Las cuentas que ya tengan un rol cambiado en una base existente no se tocan: desde la base no se puede saber cómo se creó cada una.
- Un nuevo rol de plataforma (soporte u otro) necesitará su propia decisión; por defecto, cumple los puntos 1 a 3 como el administrador.
