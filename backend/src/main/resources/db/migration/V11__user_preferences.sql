-- V11__user_preferences.sql
-- Opciones de la interfaz de cada usuario («Mi cuenta», docs/mi-cuenta-diseno-tecnico.md §1).
-- Una columna por opción, con su valor por defecto: los usuarios existentes quedan con la opción apagada.

-- «Mostrar flechas para mover tareas» (accesibilidad), desactivada por defecto.
ALTER TABLE app_user
    ADD COLUMN show_move_arrows BOOLEAN NOT NULL DEFAULT FALSE;
