package com.kanban.boards.entity;

import java.util.EnumSet;
import java.util.Set;

import static com.kanban.boards.entity.BoardPermission.*;

/**
 * Perfiles fijos del Hito 2b (especificación §5, D4). Son plantillas: el miembro guarda sus permisos, no el perfil.
 * Un conjunto que no coincide exactamente con ninguno es «A medida» ({@code CUSTOM}, diseño §2.1, PO-1).
 */
public enum BoardProfile {
    READER(EnumSet.noneOf(BoardPermission.class)),
    BASIC(EnumSet.of(TASK_EDIT, TASK_MOVE)),
    COLLABORATOR(EnumSet.of(TASK_EDIT, TASK_MOVE, TASK_ARCHIVE, TASK_DELETE, COLUMN_MANAGE, SWIMLANE_MANAGE));

    private final Set<BoardPermission> permissions;

    BoardProfile(EnumSet<BoardPermission> permissions) {
        this.permissions = Set.copyOf(permissions);
    }

    public EnumSet<BoardPermission> permissions() {
        return permissions.isEmpty() ? EnumSet.noneOf(BoardPermission.class) : EnumSet.copyOf(permissions);
    }

    /** Nombre del perfil que coincide exactamente con los permisos, o {@code "CUSTOM"}. */
    public static String nameFor(Set<BoardPermission> granted) {
        for (BoardProfile profile : values()) {
            if (profile.permissions.equals(granted)) return profile.name();
        }
        return "CUSTOM";
    }
}
