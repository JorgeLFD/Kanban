# Hito 2b — Colaboración y permisos por tablero

- **Versión:** 1.0 — **APROBADA POR EL PO el 27/11/2026.** Fuente de verdad funcional del Hito 2b. Si el desarrollo o las pruebas muestran algo mejorable, se estudia con el PO y se cambia aquí.
- **Historia:** v0.1–v0.3, borradores del 27/11/2026 con las respuestas del PO a D1–D7 (§10); v1.0, aprobación con un cambio en D3 (cualquiera con el permiso puede dar todos los permisos).
- **Parte de:** la especificación del Hito 2a ([`v0.4`](hito-2a-especificacion-funcional-v0.4.md)), que sigue vigente en todo lo que esta no cambia. Recoge lo que ya estaba aprobado para el 2b: v0.4 §2, §3.2, §3.3, §9 y §10.4; `ARCH-001`, `ARCH-002` y `ARCH-003` del [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md).
- **Marcas:** **[Aprobado]** viene de un documento aprobado antes; **[PO]** lo decidió el PO al revisar este documento; **[Propuesta]** lo propuso Claude y quedó aprobado con el documento.

## 1. Objetivo

Que un tablero deje de ser de una sola persona: su propietario puede añadir a otros usuarios como miembros y decidir qué puede hacer cada uno. Cada miembro ve el tablero, trabaja en él según sus permisos y ve al momento lo que hacen los demás.

## 2. Alcance

**Incluido:**

- Añadir y retirar miembros de un tablero.
- Pasar la propiedad de un tablero a otro miembro. **[PO]**
- Permisos por miembro, con perfiles que sirven de plantilla.
- Comprobación de permisos en el servidor en todas las operaciones del tablero.
- Pantalla que se adapta a los permisos de cada uno.
- Listado de tableros con los propios y los compartidos.
- Tiempo real entre usuarios distintos: los cambios de uno se ven en las pantallas de los demás miembros.

**Fuera de este hito:**

- Equipos o espacios de trabajo (`ARCH-003`): la colaboración es siempre por tablero. **[Aprobado]**
- **Todo lo que necesita correo electrónico** va en un bloque propio, posterior al 2b (`ARCH-005`) **[PO, D6]**: invitar al tablero por correo a quien no tiene cuenta, registro libre con correo de confirmación, y recuperación de contraseña. Mientras tanto, las cuentas las sigue creando el administrador, como hoy. *Corregido el 27/11/2026 (PO, [`ADR-004`](ADR-004-roles-de-plataforma.md)):* el alta de usuarios por el administrador no se retira; se queda también después del bloque de correo.
- Eliminar definitivamente un tablero. Aparece en el catálogo, pero es funcionalidad futura. **[Aprobado]**
- Comentarios, responsables de tareas, avisos personales y el resto de lo excluido en v0.4 §1.

## 3. Quién es quién

- **Propietario:** quien crea el tablero. Siempre es miembro y siempre tiene todos los permisos; nadie puede quitárselos ni retirarlo. **[Aprobado]**
- **Miembro:** usuario `USER` añadido al tablero. Tiene exactamente los permisos que tenga guardados. **[Aprobado]**
- **ADMIN global:** sigue igual que en el 2a: consulta todos los tableros en solo lectura, no es miembro y no gestiona miembros. **[Aprobado]**
- **Usuario desactivado:** sigue en la lista de miembros, marcado como inactivo. No puede entrar en la aplicación, así que no opera. Se puede retirar del tablero como a cualquier otro miembro. **[Propuesta]**
- **Ver el tablero:** basta con ser miembro; no hace falta ningún permiso. **[Propuesta]**

## 4. Catálogo de permisos

Es el catálogo de v0.4 §9, sin el permiso futuro de eliminar tableros. Quedan 12 permisos. Los grupos son los cuatro de `ARCH-002`; la asignación de cada permiso a un grupo es **[Propuesta]**.

| Grupo | Permiso | Qué permite |
|---|---|---|
| **Tareas** | Crear y editar tareas | Alta, cambio de código y de título |
| | Mover tareas | Mover y reordenar, con flechas o arrastrando |
| | Archivar y restaurar tareas | Archivarlas y devolverlas desde el Archivo |
| | Eliminar tareas | Borrarlas definitivamente, activas o archivadas |
| **Configuración** | Gestionar columnas | Crear, renombrar, reordenar, configurar WIP, archivar y restaurar |
| | Eliminar columnas | Borrar columnas |
| | Gestionar swimlanes | Crear, renombrar y reordenar |
| | Eliminar swimlanes | Borrar swimlanes |
| **Administración** | Editar el tablero | Nombre y descripción |
| | Archivar y restaurar el tablero | — |
| **Colaboración** | Añadir y retirar miembros | — |
| | Cambiar permisos de otros miembros | — |

Reglas que ya estaban aprobadas en v0.4 §4 y §9:

- Crear y editar tareas es un mismo permiso; el código no tiene permiso propio.
- Mover y reordenar es un único permiso.
- Eliminar una columna con tareas exige también «Eliminar tareas».
- Archivar o restaurar una columna exige también «Archivar y restaurar tareas». No hay atajos.
- Un tablero archivado es de solo lectura para todos; para restaurarlo hace falta «Archivar y restaurar el tablero».

## 5. Perfiles

Un perfil es una plantilla para no marcar los permisos uno a uno. Lo que se guarda en cada miembro son sus permisos, no el perfil, así que cambiar una plantilla no cambia a quien ya la usó. **[Aprobado]**

Contenido de los perfiles iniciales. **[PO, D4]**

| Perfil | Permisos |
|---|---|
| **Lector** | Ninguno: solo ve el tablero, busca y consulta el Archivo |
| **Básico** | Crear y editar tareas; mover tareas |
| **Colaborador** | Los cuatro de Tareas, más gestionar columnas y gestionar swimlanes (sin eliminarlos) |
| **A medida** | Se parte de cualquier perfil y se marcan o desmarcan permisos sueltos |

v0.4 dice que los perfiles serán editables y que se podrán crear perfiles propios. **Queda para después del 2b** **[PO, D2]**: en este hito los cuatro perfiles son fijos y los permisos sueltos se ajustan con «A medida».

## 6. Gestión de miembros

- **Añadir:** quien tiene «Añadir y retirar miembros» busca entre los usuarios activos por nombre o por usuario (se muestran nombre y usuario, nunca el correo; como mucho 10 resultados), elige un perfil y lo añade. El miembro entra al momento, sin tener que aceptar nada. **[PO, D1]**
- **Invitar por correo** a quien no tiene cuenta: en el bloque de correo (`ARCH-005`), no en este hito. **[PO, D6]**
- **Retirar:** el retirado deja de ver el tablero al momento. Si lo tenía abierto, la pantalla le avisa y le devuelve a la lista de tableros.
- **Salir:** un miembro puede dejar un tablero por su cuenta; el propietario no. **[Propuesta]**
- **Cambiar permisos:** en el mismo diálogo, con el perfil como punto de partida y los permisos marcables uno a uno.
- **Reglas de la gestión de miembros** **[1 y 2, Aprobado; 3 y 4, PO, D3]**:
  1. Nadie puede cambiarse sus propios permisos.
  2. Nadie puede tocar al propietario: ni retirarlo ni cambiar sus permisos.
  3. Quien tiene «Añadir y retirar miembros» puede añadir con cualquier perfil y retirar a cualquier miembro, salvo al propietario, aunque ese miembro tenga más permisos que él.
  4. Quien tiene «Cambiar permisos de otros miembros» puede dar y quitar cualquier permiso a cualquier miembro, salvo al propietario, tenga él esos permisos o no.
  - Esto **sustituye** la regla de v0.4 §9 «no puede conceder permisos que él mismo no tenga»: el PO prefiere una lógica sencilla. Consecuencia que conviene saber: dar «Cambiar permisos de otros miembros» a alguien equivale a confiarle el tablero entero, salvo al propietario, porque podría dárselo todo a otro miembro. La regla 1 sigue impidiendo que se lo dé a sí mismo.
- **Dos personas a la vez:** si dos cambian el mismo miembro al mismo tiempo, se aplica el primero y el segundo recibe el aviso de siempre: el dato cambió, se recarga. **[Aprobado, v0.4 §10.4]**
- **Pasar la propiedad** **[PO, D5]**:
  - Solo el propietario puede hacerlo, y solo a un miembro activo del tablero, con confirmación.
  - El nuevo propietario pasa a tener todos los permisos.
  - El antiguo sigue como miembro con todos los permisos guardados. Desde ese momento es un miembro más: el nuevo propietario puede recortarle o retirarle.

## 7. Pantalla

- **Cabecera:** icono de miembros con su número; al pulsarlo, la lista de miembros con su perfil. La ven todos los miembros. Quien tenga permiso ve además «Gestionar miembros». **[Aprobado, v0.4 §3.3]**
- **Botones según permisos:** cada usuario solo ve los botones de lo que puede hacer. Por ejemplo, quien no puede mover tareas no ve las flechas y no puede arrastrar. Aun así, el servidor comprueba siempre los permisos: la pantalla solo evita ofrecer lo que se va a rechazar. **[Aprobado]**
- **Cambio de permisos con el tablero abierto:** la pantalla se ajusta sola, sin recargar. Una operación que ya no esté permitida se rechaza con un mensaje claro. **[Propuesta]**
- **Lista de tableros:** propios y compartidos juntos, con el tipo de acceso de cada uno: «Propietario» o el nombre del perfil; «A medida» si se tocaron permisos sueltos. **[Aprobado, v0.4 §3.2]**

## 8. Tiempo real

- Los avisos de cambios llegan a todos los miembros con el tablero abierto, y al ADMIN si lo está consultando. **[Aprobado]**
- Un miembro retirado deja de recibir avisos de ese tablero al momento, aunque tuviera la pantalla abierta. **[Propuesta]**
- Añadir, retirar y cambiar permisos también generan aviso, para que la lista de miembros y los botones se actualicen solos. **[Propuesta]**

## 9. Criterios de aceptación

Se deberá demostrar, con pruebas automáticas y una prueba manual con dos usuarios reales distintos:

1. El propietario añade un miembro y este ve el tablero en su lista, con su tipo de acceso.
2. Cada uno de los 12 permisos permite su operación y, sin él, la operación se rechaza en el servidor (no basta con ocultar el botón).
3. Las operaciones que exigen dos permisos (eliminar columna con tareas, archivar columna) se rechazan si falta cualquiera de los dos.
4. Un Lector ve el tablero, busca y consulta el Archivo, pero no puede cambiar nada.
5. Las reglas de §6 se cumplen, incluso con peticiones hechas a mano contra el servidor: nadie se cambia sus propios permisos ni toca al propietario.
6. El propietario no puede perder permisos, ser retirado ni salir del tablero.
7. Un miembro retirado deja de ver el tablero y de recibir sus avisos al momento.
8. Dos miembros trabajando a la vez ven los cambios del otro; si chocan, prevalece el primero y el segundo recibe aviso.
9. La pantalla de cada miembro muestra solo lo que puede hacer y se ajusta sola al cambiarle los permisos.
10. El ADMIN global sigue en solo lectura y no puede gestionar miembros.
11. Un tablero archivado sigue siendo de solo lectura para todos sus miembros.
12. Los tableros que ya existen siguen igual: su propietario conserva todo y no aparecen miembros nuevos.
13. Al pasar la propiedad, el nuevo propietario tiene todo y el antiguo queda como miembro; nadie más que el propietario puede hacerlo.

## 10. Decisiones del PO

Todas resueltas por el PO el 27/11/2026.

- **D1 — Cómo se añade a la gente:** buscador de usuarios activos por nombre o usuario (§6). La invitación por correo a quien no tiene cuenta se pidió aquí, pero va al bloque de correo (D6).
- **D2 — Perfiles editables y propios:** después del 2b.
- **D3 — Alcance de los permisos de miembros:** con «Añadir y retirar miembros» se puede retirar a cualquiera; con «Cambiar permisos de otros miembros» se puede dar o quitar cualquier permiso, tenga uno esos permisos o no. Siempre salvo al propietario y salvo a uno mismo (§6, reglas 3 y 4). Sustituye la regla de v0.4 §9 sobre no conceder permisos propios que no se tienen.
- **D4 — Contenido de los perfiles:** la tabla de §5.
- **D5 — Pasar la propiedad:** el PO lo prefiere en este hito y lo deja a criterio técnico. **Se incluye**: con miembros y permisos ya hechos es una operación pequeña (cambiar el propietario y guardar los permisos del antiguo). Dejarla para después obligaría a volver a abrir el mismo código. Reglas en §6.
- **D6 — Correo electrónico:** todo lo que lo necesita se hace junto, en un bloque propio posterior al 2b (`ARCH-005`).
- **D7 — Cuentas creadas con una invitación:** se crearán solas, sin aprobación del administrador. Se aplicará en el bloque de correo (`ARCH-005`).

## 11. Unidades propuestas

Se mantiene el modelo de ADR-002: una unidad por sesión, cada una con sus pruebas, su prueba manual y su PR.

| # | Unidad | Qué deja hecho | Se ve en pantalla |
|---|---|---|---|
| 2b-0 | **Diseño técnico** | La especificación ya está aprobada. Un diseño técnico corto: cómo se guardan los permisos, migración V10 y cómo se comprueban los permisos en un solo sitio. | No |
| 2b-1 | **Permisos en el servidor** | Las 21 operaciones de escritura (18 de columnas, swimlanes y tareas, y 3 del tablero), que hoy exigen ser el propietario, pasan a pedir su permiso concreto. Los tableros que ya existen siguen igual, porque su único miembro es el propietario. Prueba de cada permiso: con él se acepta y sin él se rechaza. | No (no cambia nada para el usuario) |
| 2b-2 | **Miembros en el servidor** | Listar, buscar usuarios, añadir, cambiar permisos, retirar, salir y pasar la propiedad, con las reglas de §6, la concurrencia y el corte del tiempo real al retirar a alguien. | No |
| 2b-3 | **Miembros en pantalla** | Lista de tableros con los compartidos y su tipo de acceso; icono y lista de miembros; diálogo de gestión con perfiles; pasar la propiedad; botones según permisos. | Sí |
| 2b-4 | **Cierre del Hito 2b** | Repaso de los 13 criterios de §9, prueba manual con dos usuarios reales distintos e informe de cierre. | — |

Van en orden: cada una necesita la anterior. La 2b-1 se puede publicar sola sin que cambie nada para el usuario; desde la 2b-3 el PO ya puede probar con otra persona.
