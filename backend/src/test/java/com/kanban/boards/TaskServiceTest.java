package com.kanban.boards;

import com.kanban.boards.entity.ArchiveOrigin;
import com.kanban.boards.repository.BoardColumnRepository;
import com.kanban.boards.repository.SwimlaneRepository;
import com.kanban.boards.repository.TaskReadProjection;
import com.kanban.boards.repository.TaskRepository;
import com.kanban.boards.service.BoardChildAccessService;
import com.kanban.boards.service.TaskService;
import com.kanban.shared.exception.ErrorCode;
import com.kanban.shared.exception.KanbanException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {
    @Mock TaskRepository tasks;
    @Mock BoardChildAccessService access;
    @Mock BoardColumnRepository columns;
    @Mock SwimlaneRepository swimlanes;
    @Mock UserDetails principal;
    @Mock jakarta.persistence.EntityManager entityManager;
    @Mock com.kanban.boards.repository.TaskCommentRepository comments;
    @Mock com.kanban.boards.repository.TaskAssigneeRepository assignees;
    @Mock com.kanban.boards.repository.BoardMemberRepository members;

    private TaskService service;
    private final UUID boardId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new TaskService(tasks, access, columns, swimlanes, entityManager,
                new com.kanban.boards.service.TaskDescriptionSanitizer(), comments, assignees, members);
    }

    @Test
    void listValidatesUnassignedAndSwimlaneCombination() {
        assertThatThrownBy(() -> service.list(boardId, null, null, UUID.randomUUID(), true, false, principal))
                .isInstanceOfSatisfying(KanbanException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        verifyNoInteractions(tasks, columns, swimlanes);
    }

    @Test
    void listValidatesResourceOwnershipBeforeQuery() {
        UUID columnId = UUID.randomUUID();
        when(columns.existsByIdAndBoardId(columnId, boardId)).thenReturn(false);

        assertThatThrownBy(() -> service.list(boardId, "  texto ", columnId, null, false, false, principal))
                .isInstanceOfSatisfying(KanbanException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.COLUMN_NOT_FOUND));
        verifyNoInteractions(tasks);
    }

    @Test
    void listMapsArchivedFlagWithoutExposingArchivedPosition() {
        TaskReadProjection projection = projection(UUID.randomUUID(), Instant.now(), ArchiveOrigin.INDIVIDUAL.name());
        when(tasks.findForRead(boardId, null, null, null, false, "texto", true)).thenReturn(List.of(projection));

        var response = service.list(boardId, " texto ", null, null, false, true, principal);

        assertThat(response).singleElement().satisfies(task -> {
            assertThat(task.archived()).isTrue();
            assertThat(task.archiveOrigin()).isEqualTo(ArchiveOrigin.INDIVIDUAL);
        });
    }

    @Test
    void getReturnsUnavailableForWrongStateOrBoard() {
        UUID taskId = UUID.randomUUID();
        when(tasks.findForRead(boardId, taskId, null, null, false, null, false)).thenReturn(List.of());

        assertThatThrownBy(() -> service.get(boardId, taskId, false, principal))
                .isInstanceOfSatisfying(KanbanException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.TASK_NOT_FOUND));
    }

    @Test
    void emptyListIsReturnedWithoutSpecialError() {
        when(tasks.findForRead(boardId, null, null, null, false, null, false)).thenReturn(List.of());

        assertThat(service.list(boardId, null, null, null, false, false, principal)).isEmpty();
    }

    private static TaskReadProjection projection(UUID id, Instant archivedAt, String origin) {
        return new TaskReadProjection() {
            public UUID getId() { return id; }
            public UUID getBoardId() { return UUID.randomUUID(); }
            public UUID getColumnId() { return UUID.randomUUID(); }
            public UUID getSwimlaneId() { return null; }
            public String getCode() { return "T-1"; }
            public String getTitle() { return "Title"; }
            public Long getPosition() { return null; }
            public Instant getArchivedAt() { return archivedAt; }
            public String getArchiveOrigin() { return origin; }
            public Instant getCreatedAt() { return Instant.EPOCH; }
            public Instant getUpdatedAt() { return Instant.EPOCH; }
            public long getVersion() { return 0; }
            public long getTitleVersion() { return 0; }
            public long getDescriptionVersion() { return 0; }
            public String getColor() { return null; }
            public String getPriority() { return "MEDIUM"; }
            public java.time.LocalDate getDueDate() { return null; }
            public Instant getDueAt() { return null; }
            public String getDueNote() { return null; }
            public long getDeadlineVersion() { return 0; }
            public String getDescription() { return null; }
        };
    }
}