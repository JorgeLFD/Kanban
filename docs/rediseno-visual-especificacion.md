# Primer rediseño visual — especificación

- **Estado:** APROBADA por el PO el 30/12/2026 (respuestas en §8). Ampliada el mismo día con el nombre **Kanbanana**, la presentación diseñada por el PO y su paleta (R9–R13).
- **Origen:** orden de trabajo decidido por el PO el 30/12/2026 ([`PROJECT_STATUS.md`](PROJECT_STATUS.md), «Siguiente sesión»).
- **Referencias:** `C:\dev\ejemplos_disenho_tablero\landing_page_ejemplo_1.png` (presentación y paleta, diseño del PO; sin la mascota), `canvaso.jpg` (solo como estilo), `ejemplo_detalle_tarjeta.jpg` (ficha), `PickolabStudio*.webp` (apoyo). No se copian su nombre, logotipo, textos ni apartados.
- **Deja sitio a:** [`hito-3-alcance-aproximado.md`](hito-3-alcance-aproximado.md) §3, sin programar nada de él.

## 1. Qué es y por qué

Cambiar el aspecto de la aplicación antes del Hito 3, para que lo nuevo (prioridad, responsables, fecha límite, comentarios, filtros) se construya ya sobre el aspecto definitivo y no haya que rehacer pantallas dos veces.

Es un cambio de **aspecto y distribución**. No cambia reglas, permisos ni datos. El servidor no se toca.

## 2. Dirección visual

Claro, limpio y tranquilo: fondo gris muy suave, superficies blancas, bordes finos en lugar de sombras marcadas y mucho aire. La paleta sale de la presentación diseñada por el PO (R9): amarillo banana y azul marino. Lo que llama la atención es el contenido (las tareas), no el marco.

- **Amarillo banana `#fec706`:** marca y acción principal (botones «Entrar», «Crear», «Guardar»…), con el texto en azul marino (10,8 : 1). Nunca como color de texto sobre blanco (1,6 : 1; hace falta 4,5 : 1) (R10).
- **Azul marino `#141c32`:** títulos, enlaces (subrayados en amarillo), foco y códigos de tarea (16,9 : 1 sobre blanco) (R10).
- **Letra:** Fredoka (redondeada, como la del diseño) en el nombre y los títulos; Inter en el resto. Las dos, servidas desde la propia aplicación (R11).
- **Columnas del tablero:** siguen neutras (gris claro). Los tonos gris, azul y verde de las columnas solo están en el tablero dibujado de la presentación (R12).
- **Grises:** fríos y pocos (fondo, borde, texto secundario, texto principal), todos con contraste suficiente.
- **Forma:** esquinas de 8 px en tarjetas y campos, 12 px en paneles y diálogos; sombra solo al levantar una tarjeta al arrastrarla y en los diálogos.
- **Marca:** el nombre es **«Kanbanana»**, con «banana» en amarillo, y el logotipo es una banana con tres destellos, dibujada en SVG (R9). En tamaños pequeños (barra superior, pie) va sin destellos.
- Todo sale de las variables de [`_tokens.scss`](../frontend/src/styles/_tokens.scss): se cambian los valores y se añaden los que falten; los componentes siguen usando `var(--…)`.

## 3. Estructura común

- **Barra superior** en todas las pantallas con sesión: logotipo a la izquierda, ruta de navegación («Tableros › Nombre del tablero») y, a la derecha, el botón con tu nombre (menú de usuario actual, sin cambios de contenido: «Mi cuenta», «Administrar usuarios» solo ADMIN, «Cerrar sesión»). No hay barra lateral (R2).
- `index.html` pasa a `lang="es"` y título «Kanbanana» (hoy dice `en` y «Frontend»), con la banana como icono.
- Fechas en español («21 dic 2026»), con el idioma `es` registrado en Angular.
- Modo oscuro: más adelante (R4).

## 4. Pantallas

### 4.1 Página de presentación (nueva)

- Pública. La ve quien abre la dirección principal (`/`) **sin sesión**; con sesión, `/` sigue siendo la lista de tableros. Los enlaces directos a un tablero sin sesión siguen llevando al acceso, como hoy.
- Sigue el diseño del PO (R9), con los textos en castellano: a la izquierda el logotipo y «Kanbanana», el titular «Organiza tu trabajo de forma sencilla», la frase «Un tablero Kanban rápido, flexible e intuitivo para ti y tu equipo.» y el botón «Entrar» (va al acceso).
- A la derecha, un tablero dibujado con HTML y CSS, sin capturas (R1): ventana de navegador azul marino con sus tres puntos, columnas «Por hacer», «En curso» y «Hecho» con su número de tarjetas, tarjetas con una píldora de color y líneas grises, y un hueco discontinuo en «En curso». **Sin la mascota**: la tarjeta que llevaba queda flotando, ladeada, como saliendo del tablero hacia «En curso». Detrás, las ondas amarillas del diseño, en SVG.
- No hay registro libre todavía (`ARCH-005`): una línea dice «¿No tienes cuenta? Pídela a quien administra Kanbanana en tu equipo».
- Debajo de la portada (R13): los cinco bloques cortos con lo que la aplicación **ya hace** (columnas y swimlanes, límites WIP, cambios en tiempo real, miembros con permisos, archivo), cada uno con una píldora de color como las tarjetas, y el pie. Nada de lo que aún no existe.
- En móvil, todo en una columna: el texto arriba y el tablero dibujado debajo, con las tres columnas en pequeño.

### 4.2 Acceso

- Mismo formulario, mismos mensajes y mismo comportamiento.
- En escritorio, dos mitades: a la izquierda, sobre azul marino con una onda amarilla, el logotipo, «Kanbanana» y el titular de la presentación; a la derecha, «Entra en Kanbanana» y el formulario. En móvil, una sola columna con el formulario.
- Enlace «Volver», que lleva a la presentación (texto corto pedido por el PO el 30/12/2026).

### 4.3 Lista de tableros

- Tableros activos en rejilla de tarjetas. Cada tarjeta muestra los datos que pide la especificación v0.4 §3.2 y que el servidor **ya envía**: nombre, descripción (dos líneas como mucho), propietario, última modificación y tipo de acceso. Hoy solo se ven el nombre y el acceso.
- Archivados en su propio apartado debajo, como pide la v0.4 §3.2 (hoy van mezclados con una etiqueta).
- Un campo para filtrar por nombre, sobre la lista (v0.4 §3.2; hoy no existe). Filtra en la pantalla, sin pedir nada al servidor.
- «Crear tablero» como botón principal arriba a la derecha (solo USER, como hoy); abre el mismo campo de nombre.
- ADMIN: la misma pantalla, sin «Crear tablero».

### 4.4 Tablero

- **Cabecera:** nombre grande y, debajo, la descripción si la tiene. A la derecha: miembros (icono y número, como pide la v0.4 §3.3), «Archivo», ajustes «⋯» (con permiso), buscador y **un hueco reservado para «Filtros»**, que en esta unidad no se pinta. Avisos de solo lectura, de archivado y de conexión perdida, como ahora, con el aspecto nuevo.
- **Columnas:** cabecera limpia con nombre, número de tareas (o «tareas / límite» con WIP; en naranja si se supera), «+» y «⋯». Fondo de columna gris muy claro. **Todas las columnas tienen el mismo ancho fijo**, también en un tablero con una o dos; si no caben, el tablero se desplaza en horizontal (R14). **Sin swimlanes, cada columna se desplaza por su cuenta** y sus cabeceras quedan a la vista; con swimlanes se desplaza el tablero entero, como hasta ahora (R14). **Las barras de desplazamiento del tablero no se ven ni ocupan sitio:** al desplazar aparece una barra fina superpuesta al contenido, que se desvanece al parar y se puede arrastrar con el ratón (R14).
- **Swimlanes:** título fino a todo lo ancho, como hoy.
- **Tarjeta:**
  - fondo blanco, borde fino, **barrita de color en el lateral izquierdo** (hoy todas con el color de marca, porque aún no hay color por tarea);
  - código pequeño arriba y título debajo;
  - «Archivar» pasa a un icono en la esquina superior derecha de la tarjeta, con un tooltip «Archivar» que sale al pasar el ratón y al llegar con el tabulador, y su etiqueta para lectores de pantalla («Archivar CÓDIGO») (R7). Con ratón el icono aparece al pasar por la tarjeta o al llegar con el tabulador; en pantallas táctiles se ve siempre;
  - las flechas ← ↑ ↓ →, si la opción de «Mi cuenta» está encendida y hay permiso `TASK_MOVE`, van en una fila discreta al pie, como ahora;
  - **fila inferior reservada** para prioridad y fecha límite (izquierda) y número de comentarios e iniciales de responsables (derecha). En esta unidad no se pinta, porque no hay datos.
- **«⊕» de insertar columnas y swimlanes:** igual que ahora, pero más translúcido. El icono, al aparecer, se ve al 55 % y la línea discontinua al 35 %, más fina; al poner el ratón sobre el propio «⊕» o llegar con el tabulador, se ve entero.
- Arrastre, pulsación larga en táctil, WebSocket, permisos de Lector y ADMIN: sin cambios.

### 4.5 Ficha de la tarea

- Ventana centrada de unos 40 rem; en móvil ocupa toda la pantalla.
- **Barrita de color en la parte superior** (hoy, el color de marca).
- Código y título grandes. Con permiso de editar, se cambian en el sitio (R8): parecen texto, con un borde suave al pasar el ratón y el foco visible; son campos de verdad, con su etiqueta, y los errores salen junto al campo, como ahora. «Guardar» y «Cancelar» al pie. Sin permiso (Lector, ADMIN, tablero archivado), solo texto.
- **Bajo el título, una línea con la columna donde está la tarea y la fecha de creación**: «En curso • Creada el 21 dic 2026». Si tiene swimlane, también se ve (hoy ya se muestra).
- **Sitio reservado, sin pintar:** fila de datos (color, responsables, fecha límite), descripción y apartado de comentarios, en ese orden, como en la referencia.
- Cerrar con «×», con «Cerrar»/«Cancelar» y con Escape; el foco vuelve a la tarjeta.
- «Nueva tarea» sigue siendo un formulario corto con el mismo aspecto, no la ficha.

### 4.6 Lo que no se rediseña

«Archivo», «Mi cuenta», «Administrar usuarios», «Elegir contraseña» y los diálogos de ajustes y de miembros no cambian de distribución, pero **heredan** colores, letra y forma nuevos. Se revisan en las capturas para que nada quede roto o ilegible.

## 5. Lo que no se pierde (criterios de aceptación)

1. Arrastrar tarjetas en escritorio y con pulsación larga en táctil, entre columnas y swimlanes.
2. Flechas según la opción de «Mi cuenta» y el permiso `TASK_MOVE`.
3. Menú de usuario, «⊕» de columnas y swimlanes, archivar tareas, tableros y columnas.
4. Lector y ADMIN ven lo mismo que hoy y no ven controles de escritura.
5. Los cambios de otra persona llegan en tiempo real; el aviso de conexión perdida se sigue viendo.
6. Todo se usa con teclado, con el foco visible, y cada botón de solo icono tiene su etiqueta.
7. Todo se usa en móvil (375 px de ancho) sin desplazamiento horizontal fuera del tablero.
8. Contraste mínimo 4,5 : 1 en texto y 3 : 1 en iconos y bordes de campos.
9. La página de presentación se ve sin sesión en `/`; con sesión, `/` es la lista de tableros.
10. Ningún dato que el servidor no tenga aparece en pantalla.

## 6. Pruebas

- Pruebas de pantalla nuevas para: presentación (sin sesión en `/` y con sesión a la lista), lista (datos de cada tarjeta, archivados aparte, filtro por nombre), ficha (columna y fecha bajo el título; solo texto para el Lector), tarjeta (barrita de color, icono de archivar con su etiqueta). Cada una se comprueba rompiendo el código a propósito.
- `npm test`, `ng build` sin avisos y `./mvnw test` en verde.
- App real contra un PostgreSQL desechable, en escritorio y en móvil emulado, con capturas de antes y después de las cinco pantallas.

## 7. Decisiones mías, para que las revises

- La presentación vive en `/` sin sesión (no en una dirección propia), para que quien abra la dirección principal la vea primero.
- La fila inferior de la tarjeta y los apartados nuevos de la ficha no se pintan vacíos: se dejan preparados en la estructura y descritos aquí.
- Logotipo: banana dibujada a partir de la del diseño del PO, sin la mascota. Su contorno es marrón muy oscuro (`#3a2414`) en todas partes, también sobre el azul marino del acceso y en el icono de la pestaña (R14; antes, azul marino y blanco en el acceso).
- Letra de los títulos: Fredoka, la más parecida a la del diseño de las cuatro redondeadas que probé (Nunito, Fredoka, Quicksand y Outfit).
- Mitad de la marca del acceso en azul marino (como el marco del tablero dibujado) con una onda amarilla: en amarillo liso, «banana» no se leería.
- El tooltip de «Archivar» se hace con el atributo `title` del navegador más uno propio que sale también con el teclado (el del navegador solo sale con el ratón).

## 8. Decisiones del PO (30/12/2026)

| Nº | Pregunta | Decisión |
|----|----------|----------|
| R1 | ¿Qué ilustra la página de presentación? | **Un tablero dibujado** sencillo, no capturas reales (no se queda viejo con cada cambio). |
| R2 | ¿Barra lateral o solo barra superior? | **Solo barra superior.** El tablero conserva todo el ancho. |
| R3 | Letra y color de marca | **Inter**, servida desde la propia aplicación, y **azul `#2f62d8`** (contraste 5,4 : 1 sobre blanco). |
| R4 | Modo oscuro | **Más adelante.** Todos los colores quedan en variables para añadirlo sin rehacer pantallas. |
| R5 | Reparto | **Una sola unidad y un solo PR.** |
| R6 | Lista de tableros | **Se añade lo que pedía la v0.4 §3.2**: descripción, propietario, última modificación, archivados aparte y filtro por nombre. |
| R7 | «Archivar» en la tarjeta | **Icono en la esquina con tooltip** «Archivar» (también al llegar con el tabulador), con su etiqueta para lectores de pantalla. |
| R8 | Ficha | **Código y título se editan en el sitio.** |
| R9 | Nombre y presentación | **«Kanbanana»**, con el diseño de `landing_page_ejemplo_1.png` hecho en CSS y SVG, textos en castellano y **sin la mascota**: la tarjeta que llevaba queda flotando. La paleta de toda la aplicación se adapta a la de la presentación. |
| R10 | Color de botones y enlaces | **Amarillo + azul marino**: botones principales amarillos con texto azul marino; enlaces y foco en azul marino. Sustituye al azul `#2f62d8` de R3. |
| R11 | Letra | **Redondeada en los títulos** (Fredoka) e Inter en el resto. Completa R3. |
| R12 | Columnas del tablero | **Neutras.** Los tonos de columna solo en el tablero dibujado. |
| R13 | Contenido debajo de la portada | **Con los cinco bloques** (variante A), elegida por el PO después de ver las capturas de las dos. |
| R14 | Ajustes vistos por el PO (31/12/2026) | Contorno de la banana **marrón muy oscuro** en el acceso, la presentación y el icono; columnas de **ancho fijo**; **sin swimlanes, desplazamiento por columna**; barras de desplazamiento **superpuestas**, solo al desplazar. Se probó un fondo de columna más oscuro y el PO lo descartó: se queda el gris muy claro. |
