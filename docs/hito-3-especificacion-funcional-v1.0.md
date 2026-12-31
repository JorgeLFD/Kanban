# Hito 3 — Detalle de las tareas y filtros

- **Versión:** 1.0 — **APROBADA POR EL PO el 30/12/2026.** Fuente de verdad funcional del Hito 3. Si el desarrollo o las pruebas muestran algo mejorable, se estudia con el PO y se cambia aquí.
- **Historia:** v0.1, primer borrador con las respuestas 1 a 15 del PO; v0.2, con las respuestas 16 a 18 sobre cómo se guarda y se actualiza la ficha (§3.1), tras una revisión independiente del borrador; v1.0, aprobada por el PO sin cambios el 30/12/2026.
- **Parte de:** la especificación del Hito 2a ([`v0.4`](hito-2a-especificacion-funcional-v0.4.md)) y la del Hito 2b ([`v1.0`](hito-2b-especificacion-funcional-v1.0.md)), que siguen vigentes en todo lo que esta no cambia. Sustituye al borrador [`hito-3-alcance-aproximado.md`](hito-3-alcance-aproximado.md) y se monta sobre el primer rediseño visual ([`rediseno-visual-especificacion.md`](rediseno-visual-especificacion.md)), que ya dejó sitio a todo esto en la tarjeta, la ficha y la cabecera del tablero.
- **Marcas:** **[Aprobado]** viene de un documento aprobado antes; **[PO]** lo decidió el PO el 30/12/2026 (respuestas 1 a 18, §11); **[Propuesta]** lo propuso Claude y quedó aprobado con el documento.

## 1. Objetivo

Que una tarea deje de ser solo un código y un título. Cada tarea podrá llevar una descripción con formato, un color, una prioridad, una fecha límite, sus responsables y una conversación de comentarios. Con eso, el tablero se podrá filtrar para ver solo lo que interesa: lo de una persona, lo urgente, lo que vence o lo de un color.

## 2. Alcance

**Incluido** (elegido por el PO el 30/12/2026):

- Descripción de la tarea, con formato sencillo.
- Color de la tarea.
- Prioridad.
- Fecha límite, con una nota corta.
- Responsables: miembros del tablero asignados a la tarea.
- Comentarios.
- Filtros avanzados en el tablero.

**Fuera de este hito:** **[Aprobado, borrador del 30/12/2026]**

- Etiquetas, seguir una tarea (avisos de cambios), historial de cambios, subtareas y temporizador.
- Avisos de cualquier tipo: ni por correo ni dentro de la aplicación (tampoco cuando vence una fecha, cuando te asignan o cuando te comentan). El correo va en su bloque propio (`ARCH-005`). **[PO, 5]**
- Recordar los filtros: se pierden al recargar la página. **[PO, 10]**
- Colores o prioridades configurables por tablero: la paleta y los niveles son los mismos para todos. **[PO, 3 y 4]**

## 3. Reglas comunes a todo el hito

- **Quién cambia los datos de una tarea:** descripción, color, prioridad, fecha límite y responsables los cambia quien tiene el permiso «editar tareas» (`TASK_EDIT`), el mismo que hoy permite cambiar el código y el título. **No hay permisos nuevos.** **[PO, 6]**
- **Quién los ve:** todos los que ven el tablero, también el Lector y el ADMIN global, que siguen en solo lectura. **[Aprobado, 2b §3]**
- **Tareas archivadas y tableros archivados:** todo se ve, pero nada se cambia, tampoco los comentarios. Al restaurar una tarea vuelve con todos sus datos. **[Aprobado, v0.4 §7]**
- **Tiempo real:** cualquier cambio de estos datos, y cualquier comentario, se ve al momento en las pantallas de los demás miembros, como hoy. **[Aprobado, v0.4 §10]**
- **Choques y ficha abierta:** ver §3.1.
- **Crear una tarea:** el «+» de la columna sigue pidiendo solo el código y el título. Lo demás se rellena después en la ficha, y la tarea nace sin descripción, sin color, con prioridad media, sin fecha y sin responsables. **[Propuesta]**
- **Tareas que ya existen:** quedan sin descripción, sin color, con prioridad **media**, sin fecha, sin responsables y sin comentarios. **[PO, 13]**
- **Búsqueda:** el buscador del tablero sigue buscando en el código y el título; no busca en la descripción ni en los comentarios. **[Propuesta]**
- **Cómo se ve la búsqueda [PO, 31/12/2026]:** ya no hay lista de resultados. Mientras se escribe, el tablero pone en amarillo muy claro el fondo de las tarjetas que coinciden (algo más oscuro en la señalada) y atenúa las demás; «2 de 5» y las flechas (o Intro) llevan de una a otra, y el tablero se desplaza hasta ella. Escape la borra. No distingue mayúsculas ni acentos.
- **Textos y fechas:** todo en español, con fechas como «12 dic 2026». **[Aprobado, borrador]**

### 3.1. Cómo se guarda y se actualiza la ficha

- **Cada parte se guarda por separado [PO, 17]:**
  - **Lo que se elige se guarda al momento**, sin botón: color, prioridad, responsables y fecha límite (fecha y hora).
  - **Lo que se escribe tiene su propio «Guardar» y «Cancelar»:** código y título (juntos, como hoy), descripción y nota de la fecha límite. Guardar una parte no guarda ni descarta las demás.
- **Cerrar con algo sin guardar [PO, 17]:** si se cierra la ficha (×, Escape o pulsando fuera) con texto escrito y sin guardar, se pregunta «¿Descartar los cambios?». Si se responde que no, la ficha sigue abierta con lo escrito. **[Propuesta]** Escape, con el cursor dentro de un texto que se está editando, cancela primero ese texto; un segundo Escape cierra la ficha.
- **Choques solo en el mismo dato [PO, 16]:** dos personas que cambian **datos distintos** de la misma tarea a la vez no chocan. Por ejemplo, Ana cambia el color mientras Luis escribe la descripción, y la descripción de Luis se guarda sin problema. Solo hay choque cuando los dos cambian **el mismo dato**: prevalece el primero, y el segundo recibe el aviso dentro de la ficha y ve lo que guardó el otro. Lo que había escrito no se conserva, como hoy. **[Aprobado, cierre 2b]**
  - **[Propuesta]** Cuentan como un mismo dato: código y título, juntos; la descripción; el color; la prioridad; la fecha límite con su hora y su nota; los responsables. Mover, archivar y restaurar la tarea siguen como hoy.
  - **[Propuesta]** En los datos que se guardan al elegir, el choque apenas se nota: si dos personas eligen a la vez, queda lo último que llegó y las dos pantallas lo muestran.
  - **[Propuesta]** Responsables: dos personas que asignan a la vez a gente distinta no se pisan, y la tarea queda con los dos.
  - **[PO, 16]** Quitar a alguien de sus tareas al salir del tablero (§8) tampoco estropea lo que otro esté escribiendo en esas tareas.
- **Comentar no choca con editar:** un comentario no cuenta como cambiar la tarea. Quien esté editando los datos de esa tarea no recibe ningún aviso de choque por un comentario de otro. **[Propuesta]**
- **La ficha abierta se actualiza sola [PO, 18]:** si otro cambia la tarea, lo que no se está editando se actualiza al momento: la barrita de color, la prioridad, la fecha, los responsables, los comentarios y la columna. Lo que se está escribiendo no se toca. Si otro cambió ese mismo dato, el aviso llega al guardar (choque).
- **Si la tarea desaparece** con la ficha abierta (otro la archiva o la elimina), la ficha lo dice y queda de solo lectura, como hoy. **[Aprobado, cierre 2b]**

## 4. Descripción

- Texto largo y **opcional**, bajo el título en la ficha. No se ve en la tarjeta. **[Aprobado, borrador]**
- **Formato limitado [PO, 12]:** negrita, cursiva, lista con viñetas, lista numerada y enlaces, con una barra de botones encima del cuadro de texto. Nada más: ni colores, ni tamaños de letra, ni imágenes, ni tablas.
- **Enlaces [Propuesta]:** solo direcciones `http://`, `https://` y `mailto:`. Se abren en otra pestaña.
- **Seguridad [Propuesta]:** el servidor limpia todo lo que se guarda y solo deja el formato permitido. Así nadie puede colar código en la ficha de otra persona, aunque mande la petición a mano.
- **Cómo se edita [Propuesta]:** se pulsa en la descripción (o en «Añadir una descripción» si está vacía), se escribe y se pulsa «Guardar»; «Cancelar» o Escape la dejan como estaba (§3.1). Se guarda entera de una vez, no letra a letra.
- **Largo máximo [Propuesta]:** 10 000 caracteres de texto. Al pasarse se avisa y no se guarda.
- **Sin permiso:** la descripción se ve con su formato, sin barra ni botón para editar.

## 5. Color

- **Paleta fija [PO, 3]:** «sin color» (por defecto; su barrita pasa de amarilla a gris claro, para no confundirse con el «Amarillo» de la paleta: decisión PO-1 del diseño técnico, 31/12/2026) y 8 colores sin significado propio. **[Propuesta]** Rojo, naranja, amarillo, verde, turquesa, azul, morado y rosa. Los tonos exactos se eligen en el diseño técnico para que la barrita se distinga bien sobre el fondo claro.
- **Dónde se ve [Aprobado, rediseño]:** barrita lateral en la tarjeta y barrita superior en la ficha. El fondo nunca se tiñe.
- **Cómo se elige [Propuesta]:** en la fila de datos de la ficha, un selector con las 9 muestras. Cada muestra lleva su nombre («Verde», «Sin color») para el ratón y los lectores de pantalla. Se guarda al elegir.

## 6. Prioridad

- **Niveles [PO, 4 y 13]:** baja, media, alta y urgente. **Obligatoria**, con «media» por defecto. No existe «sin prioridad».
- **En la ficha:** se ve siempre y se cambia con un selector que se guarda al elegir. **[PO, 13]**
- **En la tarjeta:** solo se ven **alta** y **urgente**, para no llenar todas las tarjetas de «media». **[PO, 13]** **[Propuesta]** Cada una con su icono y su palabra, en la fila inferior de la tarjeta; urgente destaca más que alta. No se distinguen solo por el color.
- **Orden de las tarjetas:** la prioridad no reordena nada; cada tarea sigue donde se puso. **[Propuesta]**

## 7. Fecha límite

- **Qué es [PO, 5]:** una fecha, con la hora **opcional**, y una nota corta **opcional** (por ejemplo, «pendiente de entorno»). La nota solo existe si hay fecha. **[Propuesta]** Nota de 100 caracteres como máximo.
- **Hora [Propuesta]:** sin hora, la tarea vence al terminar ese día. Con hora, cada persona la ve en la hora de su ordenador.
- **Cuándo está vencida [PO, 5]:** cuando ya ha pasado. Se marca en **rojo**, en la tarjeta y en la ficha, con la palabra «Vencida» para que no dependa solo del color. **No se envía ningún aviso.**
- **[Propuesta]** Una tarea sigue marcada como vencida aunque esté en la última columna. La aplicación no sabe qué columna significa «terminada». Quien la cierre puede quitarle la fecha. Las tareas archivadas no se marcan.
- **En la tarjeta:** la fecha resumida («12 dic», o «12 dic 2027» si no es de este año); la hora y la nota, solo en la ficha. **[Aprobado, borrador]**
- **En la ficha [Propuesta]:** en la fila de datos, un selector de fecha, un campo de hora que se puede dejar vacío, la nota y «Quitar fecha». La fecha y la hora se guardan al elegirlas; la nota, con su «Guardar» (§3.1). Quitar la fecha quita también la nota.
- **Se actualiza sola [Propuesta]:** la marca «Vencida» aparece cuando pasa el momento, sin recargar la página.

## 8. Responsables

- **Quiénes [Aprobado, borrador]:** miembros del tablero. Una tarea puede tener **varios** responsables o ninguno. **[Propuesta]** Hasta 10 por tarea.
- **Cómo se asignan [Propuesta]:** en la fila de datos de la ficha, un botón abre la lista de miembros, con una casilla cada uno. Uno se puede asignar a sí mismo. No se ofrecen los usuarios desactivados.
- **En la tarjeta:** las iniciales de cada responsable en un círculo, con su nombre al pasar el ratón. **[Propuesta]** Hasta 3 círculos, y «+2» si hay más.
- **Al salir del tablero o ser retirado [PO, 9]:** la persona se quita sola de todas sus tareas en ese tablero, también de las archivadas. Los demás lo ven al momento.
- **Usuario desactivado [Propuesta]:** sigue siendo miembro (2b §3), así que sigue en sus tareas, marcado como «desactivado». Se puede quitar a mano.
- **Pasar la propiedad:** no cambia ningún responsable. **[Propuesta]**

## 9. Comentarios

- **Dónde [Aprobado, borrador]:** apartado propio en la ficha, bajo la descripción. En la tarjeta, el número de comentarios (si hay alguno).
- **Quién comenta [PO, 7]:** quien tiene «editar tareas». El Lector y el ADMIN los leen, pero no escriben.
- **Qué se ve de cada uno [PO, 14]:** autor, fecha y texto. La fecha es la del día en que se escribió («3 dic 2026»). Si se edita, en su lugar pone **«Editado 12 dic 2026»**, con la fecha de la última edición. **[Propuesta]** La fecha y la hora completas se ven al pasar el ratón.
- **Editar y borrar [PO, 8]:** cada autor edita y borra **solo los suyos**. Nadie más puede, **tampoco el propietario del tablero**. Para editar o borrar los suyos, el autor también necesita «editar tareas»: si se lo quitan, sus comentarios quedan como están. **[Propuesta]**
- **Borrar [PO, 15]:** se pide confirmación y el comentario desaparece del todo, sin dejar rastro.
- **Formato [Propuesta]:** texto sencillo con saltos de línea (el formato es solo para la descripción). De 1 a 5 000 caracteres.
- **Orden [Propuesta]:** el más reciente arriba, con el cuadro para escribir encima de la lista.
- **Autores que ya no están [Propuesta]:** si el autor sale del tablero o se desactiva, sus comentarios se quedan con su nombre.
- **Tareas eliminadas:** al eliminar una tarea definitivamente, se eliminan sus comentarios. **[Propuesta]**

## 10. Filtros

- **Dónde [Aprobado, rediseño]:** botón «Filtros» en la cabecera del tablero, junto al buscador. Al pulsarlo, se despliega con cuatro grupos:
  - **Persona:** «Asignadas a mí», cada miembro y «Sin responsable». **[Propuesta]**
  - **Prioridad:** baja, media, alta y urgente.
  - **Fecha límite:** «Vencidas», «Vencen en los próximos 7 días» (desde ahora hasta dentro de 7 días; no incluye las ya vencidas) y «Sin fecha». **[Propuesta]**
  - **Color:** los 8 colores y «Sin color».
- **Cómo se combinan [PO, 10]:** dentro de un grupo vale cualquiera de los marcados (Ana **o** Luis); entre grupos tienen que cumplirse todos (de Ana **y** urgente).
- **Qué hacen [Propuesta]:** las tarjetas que no cumplen desaparecen del tablero. Las columnas y los swimlanes se quedan, aunque queden vacíos. El contador WIP sigue contando todas las tareas, no solo las visibles.
- **Se nota que hay filtros [Propuesta]:** el botón muestra cuántos hay activos y aparece «Quitar filtros», que los quita todos de una vez.
- **Al recargar [PO, 10]:** se pierden. Tampoco pasan a otra pestaña ni a otra persona.
- **Con filtros puestos [Propuesta]:** se puede seguir trabajando (abrir, arrastrar, crear). Si una tarea deja de cumplir el filtro, por un cambio propio o de otro, desaparece al momento. Una tarea recién creada que no cumpla el filtro avisa de que existe pero está oculta.
- **Con el buscador:** son independientes. El buscador sigue mostrando su lista de resultados, sin filtrar. **[Propuesta]**
- **Lector y ADMIN:** también pueden filtrar, porque filtrar no cambia nada. **[Propuesta]**

## 11. Decisiones del PO (30/12/2026)

| # | Pregunta | Decisión |
|---|---|---|
| 1 | Orden de las unidades | Aprobado tal como está en §13. |
| 2 | Formato de la descripción | Con formato, si no es muy costoso. Ver la respuesta 12. |
| 3 | Color | Paleta fija sin significado y «sin color» por defecto. |
| 4 | Prioridad | Obligatoria, con «media» por defecto, y con el nivel «urgente». |
| 5 | Fecha límite | Fecha con hora opcional y nota corta; vencida en rojo, sin avisos. |
| 6 | Quién cambia los datos | Quien tiene «editar tareas»; sin permisos nuevos. |
| 7 | Quién comenta | Quien tiene «editar tareas»; el Lector solo lee. |
| 8 | Editar y borrar comentarios | Cada autor los suyos, con «Editado» y la fecha. El propietario **no** puede editar ni borrar los de otros. |
| 9 | Responsables que dejan el tablero | Se quitan solos de sus tareas. |
| 10 | Filtros | Se combinan y se quitan con un botón. Se pierden al recargar (para que sea más fácil). |
| 11 | Dónde se recuerdan los filtros | En ningún sitio (consecuencia de la 10). |
| 12 | Alcance del formato | Limitado: negrita, cursiva, listas y enlaces, con botones. |
| 13 | Prioridad en la tarjeta | Solo alta y urgente; en la ficha, siempre. Las tareas existentes, «media». |
| 14 | Fecha de un comentario editado | Solo «Editado 12 dic 2026», en lugar de la fecha original. |
| 15 | Comentario borrado | Desaparece del todo, tras confirmar. |
| 16 | Choques entre datos distintos | Solo hay choque si dos personas cambian el mismo dato (§3.1). |
| 17 | Cómo se guarda la ficha | Lo que se elige, al momento; lo que se escribe, con su propio «Guardar»; al cerrar con cambios sin guardar, se pregunta. |
| 18 | Ficha abierta cuando otro cambia la tarea | Se actualiza sola, salvo lo que se está escribiendo. |

## 12. Criterios de aceptación

Se deberá demostrar, con pruebas automáticas y una prueba manual con dos usuarios reales distintos:

1. Con «editar tareas» se cambian la descripción, el color, la prioridad, la fecha límite y los responsables; sin él, el servidor lo rechaza, también con peticiones hechas a mano, y la pantalla no ofrece hacerlo.
2. La descripción guarda y muestra negrita, cursiva, listas y enlaces, y el servidor quita cualquier otra cosa (por ejemplo, un `<script>` o un enlace `javascript:`) aunque llegue a mano.
3. La barrita de color de la tarjeta y de la ficha cambia al elegir el color, y el fondo no se tiñe.
4. Las tareas que ya existían quedan con prioridad media y sin los demás datos; en la tarjeta solo se ven alta y urgente.
5. Una fecha límite pasada se marca como «Vencida» en rojo, con y sin hora; una tarea archivada no se marca.
6. Solo se puede asignar a miembros del tablero; quien sale del tablero o es retirado desaparece al momento de todas sus tareas en ese tablero.
7. Quien tiene «editar tareas» comenta; el Lector y el ADMIN leen los comentarios y no pueden escribir.
8. Cada autor edita y borra solo sus comentarios; ni el propietario ni nadie más puede tocar los de otro, tampoco a mano. Al editar se ve «Editado» con la fecha de la edición; al borrar, desaparece.
9. Escribir un comentario, o cambiar otro dato de la misma tarea, no provoca un aviso de choque a quien está editando la tarea; solo choca quien cambia el mismo dato. La ficha abierta muestra al momento lo que cambian los demás, sin tocar lo que se está escribiendo, y al cerrarla con cambios sin guardar se pregunta antes de descartarlos.
10. Los filtros se combinan como dice §10, se quitan con «Quitar filtros» y se pierden al recargar. Una tarea que deja de cumplirlos desaparece al momento.
11. Dos miembros trabajando a la vez ven al momento los cambios de datos y los comentarios del otro; si chocan editando la misma tarea, prevalece el primero.
12. En una tarea archivada o un tablero archivado todo se ve y nada se puede cambiar; al restaurar, la tarea conserva todos sus datos y comentarios.
13. Todo lo anterior funciona en móvil, con el teclado y con textos en español.

## 13. Unidades propuestas

Se mantiene el modelo de [`ADR-002`](ADR-002-modelo-de-trabajo.md): una unidad por sesión, cada una con sus pruebas, su prueba en la app real y su PR. Cada unidad toca servidor y pantalla, y se puede usar en cuanto se publica. Orden aprobado por el PO (respuesta 1).

| # | Unidad | Qué deja hecho |
|---|---|---|
| 3-0 | **Especificación y diseño técnico** | Este documento (aprobado el 30/12/2026) y un diseño técnico: cómo se guardan los datos nuevos, migraciones, qué cambia en la tarea y en el tiempo real, y con qué se hace el editor de la descripción y la limpieza del formato. |
| 3-1 | **Descripción y color** | §4 y §5, con las reglas de §3.1 (guardar por partes, choques por dato, ficha que se actualiza sola), que reutilizan las siguientes. |
| 3-2 | **Prioridad y fecha límite** | §6 y §7. Llena la fila inferior de la tarjeta. |
| 3-3 | **Responsables** | §8, con la retirada automática al salir del tablero. |
| 3-4 | **Comentarios** | §9. La unidad más grande: una lista nueva con sus propios permisos. |
| 3-5 | **Filtros** | §10. Va al final porque filtra por todo lo anterior. |
| 3-6 | **Cierre del Hito 3** | Repaso de los 13 criterios de §12, prueba con dos personas reales, SonarQube e informe de cierre. |

Van en orden: cada una se apoya en la anterior.

## 14. Pendiente para el diseño técnico (3-0)

No cambia lo que ve el usuario. Se decide al diseñar:

- Qué editor de texto y qué limpiador de formato se usan, y si hace falta alguna librería nueva.
- Los tonos exactos de los 8 colores, con su contraste.
- Cómo se guardan los responsables y los comentarios, y qué avisos nuevos de tiempo real hacen falta.
- Cómo se consigue que solo choque quien cambia el mismo dato, y que los comentarios no choquen con nada (§3.1, criterio 9).
- Cómo se actualiza la ficha abierta sin tocar lo que se está escribiendo.
- Cómo se comporta el arrastre cuando hay tarjetas ocultas por un filtro, para que las ocultas no cambien de sitio.
