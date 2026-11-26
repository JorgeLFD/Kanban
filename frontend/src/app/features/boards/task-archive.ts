import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin } from 'rxjs';
import {
  BoardApiService,
  BoardResponse,
  ColumnResponse,
  TaskMutationResponse,
  TaskResponse
} from '../../core/services/board-api.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { AuthService } from '../../core/services/auth.service';

/** Codigos que indican que la lista local esta desfasada: se recarga (Rev18 §12.4). */
const STALE_CODES = ['RESOURCE_VERSION_CONFLICT', 'TASK_NOT_FOUND'];

/** Archivo de tareas de un tablero: busqueda, restaurar y eliminar definitivamente (Rev18 §12.3). */
@Component({
  selector: 'app-task-archive',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './task-archive.html',
  styleUrl: './task-archive.scss'
})
export class TaskArchiveComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

  /** Parametro de ruta /boards/:boardId/archive. */
  readonly boardId = input.required<string>();

  readonly board = signal<BoardResponse | null>(null);
  readonly tasks = signal<TaskResponse[]>([]);
  /** Activas y archivadas: una tarea archivada puede pertenecer a una columna archivada. */
  readonly columns = signal<ColumnResponse[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);

  readonly searchForm = this.fb.nonNullable.group({ q: [''] });
  readonly canEdit = computed(() => {
    const board = this.board();
    return !!board && !board.readOnly && !board.archivedAt && board.ownerId === this.auth.user()?.id;
  });

  ngOnInit(): void {
    const id = this.boardId();
    forkJoin({
      board: this.api.getBoard(id),
      active: this.api.listColumns(id),
      archived: this.api.listColumns(id, true)
    }).subscribe({
      next: data => {
        this.board.set(data.board);
        this.columns.set([...data.active, ...data.archived]);
        this.search();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  search(): void {
    this.loading.set(true);
    this.api.listArchivedTasks(this.boardId(), this.searchForm.getRawValue().q).subscribe({
      next: tasks => { this.tasks.set(tasks); this.loading.set(false); },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  columnName(columnId: string): string {
    return this.columns().find(c => c.id === columnId)?.name ?? '';
  }

  /** Especificacion §4.2: una tarea archivada por su columna no se restaura sola mientras la columna siga archivada. */
  blockedByColumn(task: TaskResponse): boolean {
    return task.archiveOrigin === 'COLUMN' && !!this.columns().find(c => c.id === task.columnId)?.archivedAt;
  }

  restore(task: TaskResponse): void {
    this.clearMessages();
    this.busy.set(true);
    this.api.restoreTask(this.boardId(), task).subscribe({
      next: result => {
        this.busy.set(false);
        this.notice.set(this.restoredMessage(task, result));
        this.search();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  remove(task: TaskResponse): void {
    if (!confirm(`¿Eliminar definitivamente la tarea ${task.code}? No se podra recuperar.`)) return;
    this.clearMessages();
    this.busy.set(true);
    this.api.deleteTask(this.boardId(), task).subscribe({
      next: () => {
        this.busy.set(false);
        this.notice.set(`Tarea ${task.code} eliminada.`);
        this.search();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  private restoredMessage(task: TaskResponse, result: TaskMutationResponse): string {
    const parts = [`Tarea ${task.code} restaurada.`];
    if (result.operation.locationChanged && result.operation.alternativeColumnId) {
      parts.push(`Su columna esta archivada, asi que se ha colocado en «${this.columnName(result.operation.alternativeColumnId)}».`);
    }
    if (result.operation.wipWarning) parts.push('La columna supera su limite WIP.');
    return parts.join(' ');
  }

  private fail(err: HttpErrorResponse): void {
    this.busy.set(false);
    this.loading.set(false);
    this.error.set(this.apiError.getMessage(err));
    if (STALE_CODES.includes(err.error?.code)) this.search();
  }

  private clearMessages(): void {
    this.error.set(null);
    this.notice.set(null);
  }
}
