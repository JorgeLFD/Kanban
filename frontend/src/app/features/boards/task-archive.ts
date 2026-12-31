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
import { screenBreadcrumb } from '../../core/services/breadcrumb.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { ToastService } from '../../core/services/toast.service';
import { deleteColumnQuestion } from './board-layout';
import { PERMISSION_LOST_MESSAGE, can, canArchiveColumn, canDeleteColumn } from './board-permissions';
import { TaskSheetComponent } from './task-sheet/task-sheet';
import { taskColorValue } from '../../shared/task-colors';

/** Codigos que indican que la lista local esta desfasada: se recarga (Rev18 §12.4). */
const STALE_CODES = ['RESOURCE_VERSION_CONFLICT', 'TASK_NOT_FOUND', 'COLUMN_NOT_FOUND', 'COLUMN_ALREADY_ACTIVE'];

/**
 * Archivo de un tablero (Rev18 §12.3): columnas archivadas, que se restauran o eliminan, y tareas archivadas, con
 * busqueda, restaurar y eliminar definitivamente.
 */
@Component({
  selector: 'app-task-archive',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, TaskSheetComponent],
  templateUrl: './task-archive.html',
  styleUrl: './task-archive.scss'
})
export class TaskArchiveComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly toast = inject(ToastService);
  private readonly fb = inject(FormBuilder);
  /** Ruta de la barra superior: «Tableros › tablero › Archivo». */
  private readonly setBreadcrumb = screenBreadcrumb();

  /** Parametro de ruta /boards/:boardId/archive. */
  readonly boardId = input.required<string>();

  readonly board = signal<BoardResponse | null>(null);
  readonly tasks = signal<TaskResponse[]>([]);
  /** Activas y archivadas: una tarea archivada puede pertenecer a una columna archivada. */
  readonly columns = signal<ColumnResponse[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  /** Tarea archivada con la ficha abierta, en solo lectura (diseño del Hito 3, §7.1; criterio 12). */
  readonly openedTask = signal<TaskResponse | null>(null);
  readonly taskColorValue = taskColorValue;

  readonly archivedColumns = computed(() =>
    this.columns().filter(c => c.archivedAt).sort((a, b) => a.name.localeCompare(b.name)));

  readonly searchForm = this.fb.nonNullable.group({ q: [''] });
  /** Diseno 2b §6.2: restaurar tareas con TASK_ARCHIVE, eliminarlas con TASK_DELETE. */
  readonly canRestoreTasks = computed(() => can(this.board(), 'TASK_ARCHIVE'));
  readonly canDeleteTasks = computed(() => can(this.board(), 'TASK_DELETE'));
  /** Restaurar una columna exige gestionar columnas y archivar tareas. */
  readonly canRestoreColumns = computed(() => canArchiveColumn(this.board()));

  canDeleteColumn(column: ColumnResponse): boolean {
    return canDeleteColumn(this.board(), column);
  }

  ngOnInit(): void {
    this.reload();
  }

  /** Relee tablero, columnas y la busqueda actual. */
  reload(): void {
    const id = this.boardId();
    forkJoin({
      board: this.api.getBoard(id),
      active: this.api.listColumns(id),
      archived: this.api.listColumns(id, true)
    }).subscribe({
      next: data => {
        this.board.set(data.board);
        this.setBreadcrumb([{ label: data.board.name, link: ['/boards', data.board.id] }, { label: 'Archivo' }]);
        this.columns.set([...data.active, ...data.archived]);
        this.search();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  /** Rev18 §8.8: vuelve al principio del tablero con todas las tareas archivadas con ella, o no se restaura nada. */
  restoreColumn(column: ColumnResponse): void {
    this.busy.set(true);
    this.api.restoreColumn(this.boardId(), column).subscribe({
      next: restored => {
        this.busy.set(false);
        const parts = [`Columna ${column.name} restaurada al principio del tablero.`];
        const overWip = restored.warning === 'WIP_LIMIT_EXCEEDED';
        if (overWip) parts.push('La columna supera su limite WIP.');
        const message = parts.join(' ');
        if (overWip) this.toast.warning(message);
        else this.toast.success(message);
        this.reload();
      },
      error: (err: HttpErrorResponse) => this.failColumn(err)
    });
  }

  removeColumn(column: ColumnResponse): void {
    if (!confirm(deleteColumnQuestion(column))) return;
    this.busy.set(true);
    this.api.deleteColumn(this.boardId(), column).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success(`Columna ${column.name} eliminada.`);
        this.reload();
      },
      error: (err: HttpErrorResponse) => this.failColumn(err)
    });
  }

  search(): void {
    this.loading.set(true);
    this.api.listArchivedTasks(this.boardId(), this.searchForm.getRawValue().q).subscribe({
      next: tasks => { this.tasks.set(tasks); this.loading.set(false); },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  openTask(task: TaskResponse): void {
    this.openedTask.set(task);
  }

  closeTask(): void {
    this.openedTask.set(null);
  }

  /** La ficha no pudo leer la tarea por un error de la pantalla (sin permiso o ya no es miembro). */
  taskSheetPageError(err: HttpErrorResponse): void {
    this.closeTask();
    this.fail(err);
  }

  columnName(columnId: string): string {
    return this.columns().find(c => c.id === columnId)?.name ?? '';
  }

  /** Especificacion §4.2: una tarea archivada por su columna no se restaura sola mientras la columna siga archivada. */
  blockedByColumn(task: TaskResponse): boolean {
    return task.archiveOrigin === 'COLUMN' && !!this.columns().find(c => c.id === task.columnId)?.archivedAt;
  }

  restore(task: TaskResponse): void {
    this.busy.set(true);
    this.api.restoreTask(this.boardId(), task).subscribe({
      next: result => {
        this.busy.set(false);
        // Con algo que conviene saber (otra columna, límite WIP superado), advertencia; si no, éxito.
        const message = this.restoredMessage(task, result);
        if (result.operation.wipWarning || result.operation.locationChanged) this.toast.warning(message);
        else this.toast.success(message);
        this.search();
      },
      error: (err: HttpErrorResponse) => this.fail(err)
    });
  }

  remove(task: TaskResponse): void {
    if (!confirm(`¿Eliminar definitivamente la tarea ${task.code}? No se podra recuperar.`)) return;
    this.busy.set(true);
    this.api.deleteTask(this.boardId(), task).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.success(`Tarea ${task.code} eliminada.`);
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

  /** Error de una operacion de columna. Si el codigo de alguna tarea ya esta en uso, se dice cual. */
  private failColumn(err: HttpErrorResponse): void {
    const codes: string[] | undefined = err.error?.conflictingCodes;
    if (err.error?.code === 'TASK_CODE_ALREADY_EXISTS' && codes?.length) {
      this.busy.set(false);
      this.toast.error(`No se puede restaurar: ya hay tareas activas con ${codes.length === 1 ? 'el codigo' : 'los codigos'} `
        + `${codes.join(', ')}. Cambia su codigo o archivalas antes.`);
      return;
    }
    this.fail(err);
    if (STALE_CODES.includes(err.error?.code)) this.reload();
  }

  private fail(err: HttpErrorResponse): void {
    this.busy.set(false);
    this.loading.set(false);
    // 403: le han quitado el permiso con la pantalla abierta. Se explica y se relee el tablero con sus permisos.
    if (err.status === 403) {
      this.toast.error(PERMISSION_LOST_MESSAGE);
      this.reload();
      return;
    }
    this.toast.error(this.apiError.getMessage(err));
    if (STALE_CODES.includes(err.error?.code)) this.search();
  }
}
