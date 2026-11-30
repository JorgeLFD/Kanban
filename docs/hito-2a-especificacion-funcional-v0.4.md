# Especificación funcional — Proyecto Kanban
## Hito 2a: Fundamentos de tableros

**Versión:** 0.4<br>
**Estado:** Aprobada<br>
**Ámbito:** Hito 2a<br>
**Proyecto:** Kanban

---

## 1. Objetivo y alcance

El Hito 2a implementa los fundamentos funcionales de los tableros Kanban: creación y gestión de tableros, columnas, swimlanes y tareas básicas, archivado y restauración, límites WIP, búsqueda y sincronización en tiempo real.

La aplicación está destinada inicialmente a un equipo de entre 5 y 15 usuarios. Se prioriza una solución sencilla, mantenible y ampliable, evitando complejidad innecesaria.

El Hito 2a debe dejar una base funcional real sobre la que construir las capacidades de colaboración y permisos del Hito 2b.

### 1.1. Fuera de alcance

No forman parte de este hito:

- Gestión de miembros del tablero y permisos granulares (Hito 2b).
- Descripción extensa de tareas.
- Prioridades configurables.
- Etiquetas.
- Asignación de usuarios a tareas.
- Comentarios.
- Historial funcional de tareas.
- Subtareas.
- Fechas límite.
- Filtros avanzados.
- Personalización avanzada de colores.
- Informes y estadísticas.
- Temporizador de tareas.
- Eliminación definitiva de tableros.

No se deben introducir anticipadamente estas funcionalidades por conveniencia técnica, salvo que sea imprescindible preparar una extensión compatible sin implementarla funcionalmente.

## 2. Usuarios y autorización

Existen dos roles globales:

- **USER:** usuario operativo de la aplicación.
- **ADMIN:** administrador global de mantenimiento y supervisión.

Cualquier usuario USER puede crear tableros. El creador pasa a ser propietario del tablero.

El ADMIN global no es un usuario operativo del tablero. Puede consultar todos los tableros, incluidos los archivados, en modo de solo lectura. No puede crear tableros ni modificarlos por el mero hecho de ser ADMIN.

Los tableros solo son visibles para sus miembros, con la excepción del ADMIN global, que puede consultarlos en modo de solo lectura.

En este hito, el propietario es el único miembro operativo inicial del tablero y dispone implícitamente de todos los permisos funcionales. La gestión de miembros y permisos se implementará en el Hito 2b.

El ADMIN global no se registra como miembro operativo de cada tablero.

## 3. Tableros

### 3.1. Creación

Un usuario USER puede crear un tablero indicando:

- Nombre obligatorio.
- Descripción opcional.

El creador será el propietario y se registrará como miembro del tablero desde su creación.

Un tablero nuevo comienza sin columnas, swimlanes ni tareas. No se crearán columnas predeterminadas automáticamente.

### 3.2. Listado

Cada usuario operativo verá conjuntamente los tableros propios y aquellos compartidos con él cuando exista esa funcionalidad en el Hito 2b.

El listado debe permitir buscar por nombre y mostrar, como mínimo:

- Nombre.
- Descripción.
- Propietario.
- Fecha de última modificación.
- Tipo de acceso del usuario.

Los tableros archivados aparecerán en una sección separada.

El ADMIN global podrá consultar todos los tableros activos y archivados en modo de solo lectura.

### 3.3. Cabecera y configuración

La cabecera del tablero debe ser minimalista.

- No se mostrará el propietario de forma prominente.
- Los miembros se representarán mediante un icono y un número.
- Al interactuar con ese indicador se mostrará un popup con los miembros.
- La consulta de miembros estará disponible para los miembros del tablero.
- El acceso a configuración solo aparecerá cuando el usuario tenga permiso.
- El nombre y la descripción podrán editarse en línea cuando el usuario tenga permiso.

La gestión de miembros no se implementa todavía.

### 3.4. Archivado y restauración

Archivar un tablero lo retira del listado de tableros activos y lo sitúa en la sección de archivados.

El archivado conserva íntegramente su estado: columnas, swimlanes, tareas, relaciones y posiciones.

Un tablero archivado es de solo lectura para todos, incluido su propietario. Para volver a modificarlo debe restaurarse.

En el Hito 2a, el propietario puede archivar y restaurar su tablero. El ADMIN global únicamente puede consultarlo.

No se permite eliminar definitivamente un tablero en este hito.

## 4. Columnas

Cada tablero puede tener cero o más columnas.

Se podrán realizar estas operaciones:

- Crear.
- Renombrar.
- Reordenar horizontalmente.
- Configurar el límite WIP.
- Archivar y restaurar.
- Eliminar.

Las columnas tendrán anchura uniforme y fija. Si no caben en pantalla, se utilizará desplazamiento horizontal; no se comprimirán para forzar su visualización.

Se permite eliminar la última columna. Un tablero puede quedarse temporalmente sin columnas.

> **Cambio decidido por el PO el 30/11/2026 (crear en el sitio):** la columna nueva ya no va siempre al final. Se crea en el hueco que se elija, como al insertar columnas en una tabla: al pasar el ratón o el foco del teclado por el borde entre dos cabeceras, y también antes de la primera y después de la última, aparece un «⊕»; al pulsarlo se abre en ese sitio un cuadro pequeño para escribir el nombre, con Crear y Cancelar, y las columnas de la derecha se desplazan una posición. En pantallas táctiles el «⊕» se ve siempre, en pequeño. Sin columnas, hay un «⊕ Añadir la primera columna» siempre visible. Desaparece el campo «Nueva columna» de la cabecera. Solo ve los «⊕» quien puede gestionar columnas: nadie en un tablero archivado, ni un Lector ni el administrador de la plataforma. En el servidor, crear una columna admite una posición opcional; sin ella la columna va al final, y una posición mayor que el total se limita al final.

### 4.1. Eliminación

Si la columna está vacía, se solicitará una confirmación estándar.

Si contiene tareas, la confirmación deberá advertir del número de tareas afectadas. La eliminación será definitiva y afectará a todas las tareas de la columna, tanto activas como archivadas, y a sus datos dependientes presentes o futuros.

La operación será atómica: si no puede completarse íntegramente, no se eliminará parcialmente.

En el Hito 2a, el propietario dispone de los permisos necesarios. En el modelo futuro, eliminar una columna con tareas exigirá tanto permiso para eliminar columnas como permiso para eliminar tareas.

No se reasignarán automáticamente las tareas a otra columna.

### 4.2. Archivado

Archivar una columna la retira de la vista activa y conserva su configuración.

Las tareas activas de la columna se archivarán automáticamente como consecuencia del archivado de la columna. Las tareas que ya estuvieran archivadas individualmente permanecerán archivadas.

Al restaurar la columna:

- Se recuperarán las tareas que estaban activas antes del archivado de la columna.
- Las tareas que ya estaban archivadas individualmente continuarán archivadas.

El archivado de columna requiere también autorización para archivar y restaurar tareas. No se contempla un bypass de permisos.

Existirá un apartado de configuración para consultar y restaurar columnas archivadas.

Las tareas archivadas como consecuencia del archivado de una columna no podrán restaurarse individualmente mientras la columna siga archivada.

### 4.3. Restauración y conflictos

La restauración de una columna debe validar el conjunto completo antes de modificar el estado.

Si alguna tarea entra en conflicto por código duplicado con una tarea activa, se rechazará la restauración completa. Se informará de los códigos conflictivos y la columna permanecerá archivada.

También se validará el límite WIP:

- En modo estricto, si la restauración supera el límite, se rechazará íntegramente.
- En modo flexible, se permitirá la restauración y se mostrará una advertencia.

No se realizarán restauraciones parciales.

## 5. Swimlanes

Los swimlanes son carriles horizontales opcionales que permiten agrupar visualmente tareas dentro de un tablero.

Son independientes de las columnas: las columnas representan etapas del flujo de trabajo y los swimlanes representan agrupaciones horizontales.

Cada tablero puede tener cero o más swimlanes. Una tarea puede no pertenecer a ninguno.

Operaciones disponibles:

- Crear mediante un botón +.
- Renombrar en línea.
- Reordenar verticalmente.
- Eliminar.

Los swimlanes no se archivan.

> **Cambio decidido por el PO el 30/11/2026 (crear en el sitio):** el swimlane nuevo se crea en el hueco que se elija, con un «⊕» entre las cabeceras de las filas (antes del primero y después del último), igual que las columnas (§4); los de debajo se desplazan una posición. «Sin asignar» sigue siempre al final y no admite insertar después. Sin swimlanes, hay un «⊕ Añadir swimlane» siempre visible. Desaparece el campo «Nuevo swimlane» de la cabecera. Solo ve los «⊕» quien puede gestionar swimlanes.

### 5.1. Tareas sin swimlane

Si el tablero no tiene swimlanes, las tareas se mostrarán directamente en sus columnas.

Si existen swimlanes, las tareas cuyo swimlane sea NULL aparecerán en una zona denominada «Sin asignar». Esta zona solo se mostrará si contiene tareas y no será una entidad configurable.

### 5.2. Eliminación

Un swimlane vacío podrá eliminarse directamente.

Si contiene tareas, se solicitará confirmación indicando el número de tareas afectadas.

Al eliminarlo, todas sus tareas pasarán a «Sin asignar», conservando:

- Su columna.
- Su posición relativa.
- Su estado de archivado.

La eliminación del swimlane no eliminará las tareas.

## 6. Límites WIP

Los límites WIP (*Work In Progress*) restringen o advierten sobre el número de tareas activas que puede contener una columna.

Son opcionales y se configuran por columna.

Cada columna podrá funcionar en uno de estos modos:

- **Flexible:** superar el límite está permitido, pero se muestra una advertencia.
- **Estricto:** superar el límite está bloqueado.

### 6.1. Recuento

El límite se aplica a la columna completa, no a cada swimlane por separado.

Se cuentan todas las tareas activas de la columna, incluidas las que no tienen swimlane.

Se excluyen:

- Tareas archivadas individualmente.
- Tareas pertenecientes a columnas archivadas.

### 6.2. Operaciones afectadas

El límite debe validarse al:

- Crear una tarea.
- Mover una tarea a una columna.
- Restaurar una tarea.
- Restaurar una columna.

En modo flexible, las operaciones se permiten con advertencia. En modo estricto, se bloquean si provocan que se supere el límite.

No existen excepciones para el propietario.

### 6.3. Modificación del límite

No se permitirá configurar o reducir un límite por debajo del número actual de tareas activas.

Se rechazará la operación y se informará de cuántas tareas deben trasladarse para poder aplicar el nuevo límite.

No se moverán ni eliminarán tareas automáticamente.

### 6.4. Presentación

La cabecera de cada columna mostrará el recuento actual y el límite configurado, con una señal visual cuando se alcance o supere el límite.

La configuración del WIP forma parte de la gestión de columnas.

## 7. Tareas

### 7.1. Datos mínimos

En el Hito 2a una tarea tendrá, como mínimo:

- Código obligatorio.
- Título obligatorio.
- Tablero al que pertenece.
- Columna.
- Swimlane opcional.
- Posición.
- Estado de archivado y datos técnicos necesarios para gestionar su archivado.
- Fechas técnicas de creación y modificación, según las convenciones del proyecto.

El código y el título aparecerán en la tarjeta y en el detalle de la tarea.

### 7.2. Código

El código se introduce manualmente y es un campo ordinario editable.

No se impondrá un prefijo, patrón ni expresión regular. Se permitirá texto libre.

Longitud máxima recomendada: 64 caracteres.

Se eliminarán los espacios sobrantes al principio y al final. Se permitirán espacios interiores.

Los códigos serán únicos dentro del tablero entre las tareas activas, sin distinguir mayúsculas y minúsculas.

Las tareas archivadas no participan en la unicidad. Por tanto, se podrá reutilizar el código de una tarea archivada.

Si se intenta restaurar una tarea cuyo código ya está ocupado por otra tarea activa, la restauración se rechazará. La tarea permanecerá archivada y no se cambiará automáticamente su código.

Si una edición genera un duplicado, se rechazará y se conservará el código anterior.

### 7.3. Título

El título es obligatorio. Longitud máxima: 255 caracteres.

Se eliminarán los espacios sobrantes al principio y al final.

### 7.4. Creación

La creación se iniciará desde el botón + de una columna.

La columna desde la que se inicia la creación quedará seleccionada inicialmente.

El formulario permitirá seleccionar un swimlane. Si no se selecciona ninguno, la tarea quedará sin asignar.

La nueva tarea se colocará al final de su grupo de destino.

### 7.5. Operaciones

En este hito se implementarán:

- Crear tarea.
- Consultar detalle.
- Editar código y título.
- Mover entre columnas.
- Asignar o cambiar swimlane.
- Reordenar.
- Archivar.
- Restaurar.
- Eliminar definitivamente.
- Buscar por código o título.

Mover una tarea incluye la posibilidad de cambiar su posición. No se trata de dos permisos distintos.

### 7.6. Tarjetas y detalle

Las tarjetas serán compactas y ocuparán el ancho de la columna.

Mostrarán:

- Código.
- Título.
- Indicador lateral de color.

La personalización avanzada del color se pospone al Hito 3.

La ficha de detalle permitirá consultar, como mínimo, el código y el título.

### 7.7. Archivado

Archivar una tarea la retira del tablero activo y la sitúa en el archivo.

La tarea conserva sus datos, pero:

- No aparece en la búsqueda normal.
- No cuenta para WIP.
- No se puede editar mientras esté archivada.
- No se puede mover ni reordenar mientras esté archivada.
- Su detalle es de solo lectura.

Podrá restaurarse o eliminarse definitivamente según los permisos disponibles.

### 7.8. Eliminación

Eliminar una tarea es definitivo y requiere confirmación.

No existe papelera ni mecanismo de recuperación.

## 8. Búsqueda

### 8.1. Búsqueda en el tablero

La búsqueda dentro de un tablero permitirá localizar tareas por código o título.

Los resultados mostrarán también su ubicación: columna y swimlane, cuando exista.

Se excluirán las tareas archivadas y las pertenecientes a columnas archivadas.

### 8.2. Archivo

El archivo dispondrá de su propio buscador por código o título.

La búsqueda normal del tablero y la búsqueda del archivo son ámbitos separados.

Los filtros avanzados se posponen al Hito 3.

## 9. Permisos previstos para el Hito 2b

Aunque la gestión efectiva de permisos no se implementa en 2a, el diseño debe ser compatible con el siguiente catálogo:

**Tablero**
- Editar nombre y descripción.
- Archivar y restaurar.
- Eliminar definitivamente (funcionalidad futura).

**Columnas**
- Gestionar: crear, renombrar, reordenar, configurar WIP, archivar y restaurar.
- Eliminar.

**Swimlanes**
- Gestionar: crear, renombrar y reordenar.
- Eliminar.

**Tareas**
- Crear y editar.
- Mover y reordenar.
- Archivar y restaurar.
- Eliminar.

**Miembros**
- Añadir y retirar miembros.
- Modificar permisos de otros miembros.

Crear y editar tareas se consideran un mismo permiso. El código es un campo ordinario, por lo que no tendrá un permiso independiente.

Mover y reordenar se consideran un único permiso.

El propietario siempre conserva todos los permisos.

Un usuario que modifica permisos no puede concederse permisos a sí mismo, modificar los del propietario ni conceder permisos que él mismo no tenga.

Los perfiles predefinidos serán editables y podrán crearse perfiles personalizados. Los permisos efectivos de cada miembro se guardarán independientemente de la plantilla utilizada.

## 10. Sincronización en tiempo real

La infraestructura de WebSockets se incorpora desde el Hito 2a para validar pronto la integración con Spring/Java.

Los cambios confirmados deberán propagarse a las sesiones abiertas de los usuarios autorizados.

### 10.1. Eventos

Se notificarán, como mínimo:

- Cambios de tablero: modificación, archivado y restauración.
- Columnas: creación, renombrado, reordenación, configuración WIP, archivado, restauración y eliminación.
- Swimlanes: creación, renombrado, reordenación y eliminación.
- Tareas: creación, edición, movimiento, reordenación, archivado, restauración y eliminación.

### 10.2. Consistencia

PostgreSQL es la fuente de verdad.

Los eventos se publicarán únicamente después de que la transacción correspondiente se haya confirmado.

Una notificación nunca sustituye a la persistencia ni constituye por sí misma una operación de negocio.

### 10.3. Reconexión

El cliente intentará reconectarse automáticamente.

Se mostrará un aviso discreto cuando se pierda la conexión.

Al recuperar la conexión, el cliente descargará el estado completo y actualizado del tablero. No se requiere reproducir un histórico de eventos perdidos.

### 10.4. Concurrencia

Cuando dos usuarios intenten realizar cambios incompatibles, prevalecerá el primer cambio confirmado.

La segunda operación será rechazada si ya no resulta válida. Se informará al usuario y se actualizará la interfaz con el estado vigente. El usuario podrá repetir la operación si sigue siendo apropiada.

En 2a las sesiones operativas simultáneas corresponden al propietario; el ADMIN global recibe información en modo de solo lectura. La colaboración operativa entre distintos usuarios se habilitará en 2b.

## 11. Interfaz y experiencia de usuario

La interfaz será minimalista, moderna y coherente.

Se priorizarán:

- Mensajes de validación claros y próximos al campo afectado.
- Confirmaciones explícitas para operaciones destructivas.
- Avisos discretos para WIP y conectividad.
- Estados de carga y error comprensibles.
- Cabecera de tablero compacta.
- Columnas de anchura uniforme.
- Desplazamiento horizontal cuando sea necesario.

Debe existir paridad funcional en escritorio, tablet y móvil.

El arrastre y soltado se soportará en escritorio. En móvil se proporcionarán alternativas táctiles adecuadas para mover y reordenar.

Se implementará accesibilidad básica: navegación por teclado, foco visible, etiquetas, contraste razonable, controles de tamaño adecuado y soporte básico para lectores de pantalla. No se exige una certificación formal.

> **Cambio decidido por el PO el 27/11/2026 (`ARCH-006` del [`TECHNICAL_BACKLOG.md`](TECHNICAL_BACKLOG.md)):** mover tareas sin arrastrar (los botones ← ↑ ↓ → de las tarjetas, que son también la vía del teclado y de los lectores de pantalla) deja de estar disponible por defecto y pasa a ser una opción de accesibilidad que activa cada usuario: «Mostrar flechas para mover tareas», desactivada por defecto. Se aplica en la unidad «Mi cuenta», junto con la opción; hasta entonces las flechas siguen visibles para todos. El resto de la accesibilidad básica de este apartado no cambia.

## 12. Persistencia y rendimiento

PostgreSQL será la fuente de verdad.

Los cambios confirmados deben persistir ante reinicios o caídas de la aplicación.

No se exige implementar en este hito una estrategia adicional de copias de seguridad; la decisión de hosting y operación se abordará posteriormente.

El rendimiento debe ser adecuado para equipos de 5–15 usuarios.

Se evitarán consultas N+1 y consultas innecesarias. No se introducirán prematuramente paginación, virtualización u optimizaciones complejas que no respondan a una necesidad real.

No se requiere auditoría funcional de los cambios de configuración. Se conservarán las fechas técnicas necesarias. El historial funcional de tareas se pospone al Hito 3.

## 13. Criterios generales de aceptación

El Hito 2a deberá demostrar, como mínimo:

1. Un USER puede crear un tablero vacío y consultarlo.
2. El propietario puede crear, renombrar, reordenar, archivar, restaurar y eliminar columnas respetando las reglas anteriores.
3. El propietario puede crear, renombrar, reordenar y eliminar swimlanes.
4. Las tareas pueden existir sin swimlane.
5. Las tareas pueden crearse, editarse, moverse, reordenarse, archivarse, restaurarse y eliminarse.
6. La unicidad del código se aplica correctamente, incluyendo concurrencia y restauraciones.
7. Los límites WIP se aplican correctamente en ambos modos.
8. El archivado y restauración conserva los estados y relaciones previstos.
9. La búsqueda normal y la del archivo respetan sus respectivos ámbitos.
10. Los cambios se propagan entre sesiones abiertas mediante WebSockets.
11. Un ADMIN global puede consultar tableros sin poder modificarlos.
12. Un tablero archivado es de solo lectura hasta su restauración.
13. Las operaciones destructivas y las operaciones con múltiples entidades son atómicas.
14. La aplicación conserva los cambios confirmados tras reinicios.

Las pruebas deben incluir backend, frontend e integración con PostgreSQL real para validar restricciones, transacciones, bloqueos y concurrencia.

Se realizarán también pruebas manuales de escritorio, tablet y móvil.

## 14. Informe de cierre

Al finalizar el hito, se entregará un informe que incluya:

- Arquitectura implementada.
- Migraciones de base de datos.
- Entidades y relaciones.
- Endpoints HTTP.
- Eventos y contrato WebSocket.
- Pruebas ejecutadas y resultados.
- Resultado de builds backend y frontend.
- Pruebas de integración y concurrencia.
- Limitaciones conocidas.
- Pasos manuales pendientes.