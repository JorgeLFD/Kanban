-- V12__task_description_color.sql
-- Hito 3, unidad 3-1 (docs/hito-3-diseno-tecnico.md §2.1 y §3): descripción con formato y color de la tarea.
--
-- description guarda el HTML ya limpio por el servidor. El límite de la especificación (10 000 caracteres de texto)
-- lo comprueba el servicio; el CHECK solo frena textos absurdos.
-- description_version y title_version son las versiones de esos datos: los choques son por dato (§3.1). La versión
-- de siempre (version) queda solo para el sitio de la tarea (columna, swimlane, orden y archivado).
-- Las tareas existentes quedan sin descripción, sin color y con las dos versiones a 0.

ALTER TABLE task
    ADD COLUMN description         TEXT,
    ADD COLUMN description_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN title_version       BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN color               VARCHAR(16),
    ADD CONSTRAINT chk_task_description_size CHECK (description IS NULL OR char_length(description) <= 100000),
    ADD CONSTRAINT chk_task_color CHECK (color IS NULL OR color IN
        ('RED','ORANGE','YELLOW','GREEN','TEAL','BLUE','PURPLE','PINK')),
    ADD CONSTRAINT chk_task_description_version CHECK (description_version >= 0),
    ADD CONSTRAINT chk_task_title_version CHECK (title_version >= 0);
