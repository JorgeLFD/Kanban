# Primer rediseño visual — diseño técnico

- **Estado:** 30/12/2026, Claude. Desarrolla la [especificación aprobada](rediseno-visual-especificacion.md) (R1 a R13).
- **Solo pantalla.** El servidor no cambia: todo lo que se muestra ya llega en `BoardResponse` y `TaskResponse`.

## 1. Aspecto común

- **Variables** ([`_tokens.scss`](../frontend/src/styles/_tokens.scss)): se cambian los valores y se conservan los nombres, así las pantallas que no se rediseñan (Archivo, «Mi cuenta», «Administrar usuarios», «Elegir contraseña», diálogos de ajustes y de miembros) heredan el aspecto nuevo sin tocarlas. Paleta de Kanbanana (R9, R10): `--color-brand` amarillo `#fec706` para la marca y el fondo de `.btn-primary`, con `--color-on-brand` azul marino; `--color-primary` pasa a azul marino `#141c32` (enlaces, foco, códigos), así lo que ya lo usaba sigue siendo legible; `--color-drop` azul para el hueco donde se suelta una tarjeta; grises fríos con contraste ≥ 4,5 : 1 para texto; esquinas de 6, 8 y 12 px. Se añade `--color-task` (color de la barrita de la tarjeta y de la ficha; hoy uno solo para todas, el amarillo).
- **Letra:** Inter variable (`@fontsource-variable/inter`) para el texto y Fredoka variable (`@fontsource-variable/fredoka`) para `h1`–`h3` y el nombre (`--font-display`, R11). Las dos con licencia OFL; el compilador las copia con la aplicación y el navegador baja solo el alfabeto latino que se usa (`unicode-range`).
- **Foco:** `:focus-visible` común con contorno de 2 px azul marino; los campos, borde azul marino y halo amarillo.
- **`index.html`:** `lang="es"`, título «Kanbanana» e icono SVG con la banana.
- **Logotipo:** `shared/logo`, SVG de la banana con la entrada `sparkles` (destellos sí o no) y `--logo-outline` para el contorno. Lo usan la barra (sin destellos), la presentación, el acceso y el pie. El nombre se escribe «Kan» + `<span class="brand-word">banana</span>`.
- **Fechas:** `shared/format-date.ts`, `formatDay(iso)` con `Intl.DateTimeFormat('es-ES')` → «21 dic 2026». No hace falta registrar el idioma de Angular, y en las pruebas da el mismo resultado.
- **Límite de 4 kB de estilos por componente** (`angular.json`): lo que no cabe en el `.scss` del tablero va a parciales globales, como ya se hace con `_board-insert.scss` y `_drag-drop.scss`: `_task-card.scss` (tarjeta) y `_task-sheet.scss` (ficha).

## 2. Barra superior y ruta de navegación

- `App` muestra con sesión: logotipo (enlace a `/`), la ruta y el menú de usuario (sin cambios).
- `core/services/breadcrumb.service.ts`: una señal con los tramos después de «Tableros». Cada pantalla pone los suyos al cargar y los quita al salir (`DestroyRef`): tablero `[nombre]`, Archivo `[nombre → tablero, «Archivo»]`, «Mi cuenta», «Administrar usuarios». En la lista, «Tableros» es la página actual (`aria-current="page"`). En móvil la ruta se corta con puntos suspensivos.
- La pantalla del tablero pierde su enlace «← Tableros» (lo sustituye la ruta). Las demás conservan el suyo: su distribución no cambia (spec §4.6).

## 3. Página de presentación y rutas

- `features/landing` (`LandingComponent`), pública.
- `core/guards/guest.guard.ts`: `canMatch` que deja pasar solo sin sesión (espera a que el estado deje de ser `unknown`, como `authGuard`).
- Rutas: `{ path: '', component: LandingComponent, canMatch: [guestGuard] }` antes de `{ path: '', component: HomeComponent, canActivate: [authGuard] }`. Sin sesión `/` encaja en la primera; con sesión, la primera no encaja y sigue a la lista. El resto de rutas y redirecciones al acceso no cambian.
- Contenido (R9): logotipo y nombre, titular, frase, «Entrar» (a `/login`), la línea de las cuentas y el tablero dibujado: HTML con `role="img"` y una descripción para lectores de pantalla, columnas de colores propios de la ilustración, una tarjeta `.art-floating` fuera de las columnas (la de la mascota) y el hueco `.art-drop`. Las ondas son un SVG detrás de la portada. Debajo, los cinco bloques y el pie (R13).
- Sus estilos pasan del límite por componente: van a `src/styles/_landing.scss`, colgados de `.landing`.

## 4. Acceso

Mismo formulario y lógica. Dos mitades en escritorio (marca a la izquierda, formulario a la derecha) y una columna en móvil. Enlace «Volver» (`/`, la presentación).

## 5. Lista de tableros

- Rejilla de tarjetas (`auto-fill, minmax(16rem, 1fr)`): nombre (enlace), descripción en dos líneas como mucho, «Propietario: Tú» o su nombre, «Modificado el …» y el tipo de acceso.
- Activos y archivados en dos apartados con su título; el de archivados solo si hay alguno.
- Filtro por nombre: `filter = signal('')`, sin mayúsculas ni acentos (`normalize('NFD')`), sobre los dos apartados. Si no coincide ninguno: «Ningún tablero se llama así».
- «Crear tablero» (solo USER) arriba a la derecha: abre el campo del nombre en la cabecera; Escape o «Cancelar» lo cierran.

## 6. Tablero

- **Cabecera:** nombre y descripción a la izquierda; a la derecha miembros, «Archivo», «⋯», buscador y un comentario que marca el sitio de «Filtros» (Hito 3). Las insignias (solo lectura, archivado, sin conexión) y «Restaurar tablero» van debajo del nombre.
- **Tarjeta:** `article.task-card` con barrita lateral (`--color-task`), botón del cuerpo (código y título), y el botón de archivar como icono absoluto en la esquina, con `aria-label="Archivar CÓDIGO"` y un tooltip propio (`span.tooltip`, `aria-hidden`) que sale con `:hover` y `:focus-visible`. Sin `title`, para que no salgan dos. Con ratón el icono aparece al pasar por la tarjeta o con el foco dentro; en táctil (`hover: none`) se ve siempre. Las flechas, si se muestran, siguen en la fila del pie. Un comentario marca la fila del Hito 3.
- **«⊕»:** al aparecer, icono al 55 % y línea de 1 px al 35 %; sobre el propio «⊕», con el foco o con su cuadro abierto, icono al 100 % y línea al 60 %. En táctil el icono queda al 55 %.

## 7. Ficha de la tarea

- Mismo `taskForm` y la misma lógica de guardar, conflictos y permisos. Cambia la presentación:
  - barrita superior de `--color-task` (no en «Nueva tarea»);
  - código y título como campos sin recuadro, que muestran borde al pasar el ratón y con el foco; con permiso se editan, sin él son de solo lectura (`readOnly`, como hoy). Las etiquetas «Código» y «Título» quedan para lectores de pantalla;
  - el título es un `textarea` que crece con el texto (`field-sizing: content`; en navegadores sin ello, dos líneas con desplazamiento). Intro guarda en lugar de saltar de línea, y al guardar los saltos de línea pegados se cambian por espacios;
  - bajo el título: columna, «Creada el …» y, si el tablero tiene swimlanes, el swimlane. La palabra «Columna:» va oculta para lectores de pantalla;
  - el `h2` («Editar tarea», «Tarea») queda solo para lectores de pantalla; en «Nueva tarea» se ve;
  - «×» arriba a la derecha (último en el orden del tabulador), Escape cierra, y `cdkTrapFocus` con captura automática mete el foco en la ficha y lo devuelve a la tarjeta al cerrar;
  - comentarios en la plantilla marcan el sitio de la fila de datos, la descripción y los comentarios (Hito 3).
- En móvil (< 600 px) ocupa toda la pantalla.

## 8. Pruebas

- **Nuevas:** `landing.spec.ts` (contenido, «Entrar», ninguna función que no exista), `guest.guard.spec.ts` y rutas con `RouterTestingHarness` (`/` sin sesión → presentación; con sesión → lista), `home.spec.ts` ampliado (datos de cada tarjeta, archivados aparte, filtro, «Crear tablero» solo USER), barra superior (logotipo y ruta), `board-redesign.spec.ts` (descripción en la cabecera, sin «← Tableros», icono de archivar con etiqueta y tooltip, ficha con columna, fecha y swimlane, Escape, Intro guarda, saltos de línea, Lector).
- Cada prueba nueva se comprueba rompiendo el código a propósito.
- Las pruebas actuales que buscan textos o clases cambiados se ajustan sin perder lo que comprueban.
- `npm test`, `ng build` sin avisos, `./mvnw test`; capturas en la app real (escritorio y 375 × 812) y comprobación de los estilos calculados del «⊕» y del contraste.
