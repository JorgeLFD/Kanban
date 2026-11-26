package com.kanban.boards.dto;

import java.util.UUID;

/** Rev18 §4.3: la tarea y, separado, el contexto de la operacion. */
public record TaskMutationResponse(TaskResponse task, Operation operation) {
    /**
     * @param locationChanged     la tarea se restauro en otra columna porque la original esta archivada (Rev18 §9.1)
     * @param alternativeColumnId columna en la que se restauro cuando {@code locationChanged}; si no, null
     */
    public record Operation(boolean wipWarning, boolean locationChanged, UUID alternativeColumnId) { }

    public static TaskMutationResponse of(TaskResponse task, boolean wipWarning) {
        return new TaskMutationResponse(task, new Operation(wipWarning, false, null));
    }

    public static TaskMutationResponse restored(TaskResponse task, boolean wipWarning, UUID alternativeColumnId) {
        return new TaskMutationResponse(task,
                new Operation(wipWarning, alternativeColumnId != null, alternativeColumnId));
    }
}
