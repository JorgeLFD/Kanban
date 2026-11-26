package com.kanban.boards.dto;

/** Rev18 §4.3: la tarea y, separado, el contexto de la operacion. */
public record TaskMutationResponse(TaskResponse task, Operation operation) {
    public record Operation(boolean wipWarning) { }

    public static TaskMutationResponse of(TaskResponse task, boolean wipWarning) {
        return new TaskMutationResponse(task, new Operation(wipWarning));
    }
}
