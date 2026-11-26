import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, forkJoin, switchMap } from 'rxjs';
import {
  BoardApiService,
  BoardResponse,
  ColumnResponse,
  SwimlaneResponse,
  TaskMutationResponse,
  TaskResponse
} from '../../core/services/board-api.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { AuthService } from '../../core/services/auth.service';
import { BoardEvent, BoardRealtimeService } from '../../core/services/board-realtime.service';
import { BoardRow, MoveDirection, boardRows, groupKey, groupTasks, moveTarget } from './board-layout';

/** Formulario abierto: alta desde el + de una columna, o edicion de una tarea. */
type TaskForm = { mode: 'create'; columnId: string } | { mode: 'edit'; task: TaskResponse };
type BoardElementForm = { mode: 'column'; column: ColumnResponse } | { mode: 'swimlane'; swimlane: SwimlaneResponse };

/** Codigos que indican que la vista local esta desfasada: se recarga el tablero (Rev18 §12.4). */
const STALE_CODES = ['RESOURCE_VERSION_CONFLICT', 'TASK_NOT_FOUND', 'COLUMN_NOT_FOUND', 'SWIMLANE_NOT_FOUND', 'COLUMN_ARCHIVED'];

@Component({
  selector: 'app-board-page',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './board-page.html',
  styleUrl: './board-page.scss',
  providers: [BoardRealtimeService]
})
export class BoardPageComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  readonly realtime = inject(BoardRealtimeService);

  /** Parametro de ruta /boards/:boardId. */
  readonly boardId = input.required<string>();

  readonly board = signal<BoardResponse | null>(null);
  readonly columns = signal<ColumnResponse[]>([]);
  readonly swimlanes = signal<SwimlaneResponse[]>([]);
  readonly tasks = signal<TaskResponse[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly taskForm = signal<TaskForm | null>(null);
  readonly boardElementForm = signal<BoardElementForm | null>(null);

  readonly groups = computed(() => groupTasks(this.tasks()));
  readonly rows = computed<BoardRow[]>(() => boardRows(this.swimlanes(), this.tasks()));
  readonly sortedColumns = computed(() => [...this.columns()].sort((a, b) => a.position - b.position));
  readonly canEdit = computed(() => {
    const board = this.board();
    return !!board && !board.readOnly && !board.archivedAt && board.ownerId === this.auth.user()?.id;
  });

  readonly form = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(64)]],
    title: ['', [Validators.required, Validators.maxLength(255)]],
    swimlaneId: ['']
  });
  // Formularios de una sola linea. Tienen que ser FormGroup: un <form> sin [formGroup] no emite ngSubmit
  // y el navegador lo envia de forma nativa, recargando la pagina.
  readonly columnForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });
  readonly swimlaneForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });
  readonly columnSettingsForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(255)]],
    // <input type="number">: Angular entrega un numero, o null si el campo esta vacio (= sin limite).
    wipLimit: [null as number | null, [Validators.min(0), Validators.pattern(/^\d+$/)]],
    wipMode: ['FLEXIBLE' as 'FLEXIBLE' | 'STRICT']
  });
  readonly swimlaneSettingsForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });

  ngOnInit(): void {
    this.reload();
    this.realtime.connect(this.boardId(), event => this.onBoardEvent(event), () => this.reload());
  }

  /**
   * Alguien cambió el tablero: se relee entero por REST (Rev18 §12.2).
   *
   * No se filtran los avisos propios: en el Hito 2a solo el propietario escribe, así que el mismo usuario puede
   * estar cambiando el tablero desde otra pestaña u otro dispositivo, y esos cambios también hay que verlos. El
   * coste es una lectura de más tras cada cambio hecho en esta pantalla.
   *
   * Un formulario abierto se conserva: si su dato quedó desfasado, al guardar el servidor responde con conflicto y la
   * pantalla avisa.
   */
  private onBoardEvent(_event: BoardEvent): void {
    this.reload();
  }

  reload(): void {
    const id = this.boardId();
    forkJoin({
      board: this.api.getBoard(id),
      columns: this.api.listColumns(id),
      swimlanes: this.api.listSwimlanes(id),
      tasks: this.api.listTasks(id)
    }).subscribe({
      next: data => {
        this.board.set(data.board);
        this.columns.set(data.columns);
        this.swimlanes.set(data.swimlanes);
        this.tasks.set(data.tasks);
        this.loading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        // Sin sesión (p. ej. al resincronizar tras un reinicio del servidor): de vuelta al acceso.
        if (err.status === 401) {
          this.realtime.disconnect();
          this.auth.sessionExpired();
          return;
        }
        this.error.set(this.apiError.getMessage(err));
        this.loading.set(false);
      }
    });
  }

  tasksIn(columnId: string, swimlaneId: string | null): TaskResponse[] {
    return this.groups().get(groupKey(columnId, swimlaneId)) ?? [];
  }

  wipLabel(column: ColumnResponse): string {
    return column.wipLimit === null ? `${column.activeTaskCount}` : `${column.activeTaskCount} / ${column.wipLimit}`;
  }

  canMove(task: TaskResponse, direction: MoveDirection): boolean {
    return moveTarget(task, direction, this.columns(), this.groups()) !== null;
  }

  // ------------------------------------------------------------------ formulario de tarea

  openCreate(columnId: string, swimlaneId: string | null = null): void {
    this.form.reset({ code: '', title: '', swimlaneId: swimlaneId ?? '' });
    this.taskForm.set({ mode: 'create', columnId });
    this.clearMessages();
  }

  openEdit(task: TaskResponse): void {
    this.form.reset({ code: task.code, title: task.title, swimlaneId: task.swimlaneId ?? '' });
    this.taskForm.set({ mode: 'edit', task });
    this.clearMessages();
  }

  closeForm(): void {
    this.taskForm.set(null);
  }

  openColumnSettings(column: ColumnResponse): void {
    this.columnSettingsForm.reset({
      name: column.name,
      wipLimit: column.wipLimit,
      wipMode: column.wipMode
    });
    this.boardElementForm.set({ mode: 'column', column });
    this.clearMessages();
  }

  openSwimlaneSettings(swimlane: SwimlaneResponse): void {
    this.swimlaneSettingsForm.reset({ name: swimlane.name });
    this.boardElementForm.set({ mode: 'swimlane', swimlane });
    this.clearMessages();
  }

  closeBoardElementForm(): void {
    this.boardElementForm.set(null);
  }

  submitColumnSettings(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'column' || this.columnSettingsForm.invalid) {
      this.columnSettingsForm.markAllAsTouched();
      return;
    }
    const column = current.column;
    const values = this.columnSettingsForm.getRawValue();
    const name = values.name.trim();
    const limit = values.wipLimit;
    const renamed = name !== column.name;
    const wipChanged = limit !== column.wipLimit || values.wipMode !== column.wipMode;
    this.clearMessages();
    if (!renamed && !wipChanged) {
      this.closeBoardElementForm();
      return;
    }
    // Nombre y WIP son dos endpoints distintos. Se comprueba antes el limite para no dejar el nombre cambiado
    // y el WIP rechazado; el servidor lo vuelve a comprobar bajo el lock del tablero.
    if (limit !== null && limit < column.activeTaskCount) {
      this.error.set(`El limite no puede ser menor que las ${column.activeTaskCount} tareas activas de la columna.`);
      return;
    }
    const request = renamed && wipChanged
      ? this.api.updateColumn(this.boardId(), column, name).pipe(
          switchMap(updated => this.api.configureColumnWip(this.boardId(), updated, limit, values.wipMode)))
      : renamed
        ? this.api.updateColumn(this.boardId(), column, name)
        : this.api.configureColumnWip(this.boardId(), column, limit, values.wipMode);
    // Si falla, se cierra el dialogo: run() recarga el tablero y al reabrirlo lleva la version vigente.
    this.run(request, () => this.closeBoardElementForm(), 'Columna actualizada.', () => this.closeBoardElementForm());
  }

  archiveColumn(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'column' || !confirm(`¿Archivar la columna ${current.column.name}? Dejara de verse en el tablero.`)) return;
    this.clearMessages();
    this.run(this.api.archiveColumn(this.boardId(), current.column), () => this.closeBoardElementForm(), 'Columna archivada.',
      () => this.closeBoardElementForm());
  }

  submitSwimlaneSettings(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'swimlane' || this.swimlaneSettingsForm.invalid) {
      this.swimlaneSettingsForm.markAllAsTouched();
      return;
    }
    this.clearMessages();
    this.run(this.api.updateSwimlane(this.boardId(), current.swimlane, this.swimlaneSettingsForm.getRawValue().name.trim()),
      () => this.closeBoardElementForm(), 'Swimlane actualizado.', () => this.closeBoardElementForm());
  }

  formColumnName(): string {
    const form = this.taskForm();
    const columnId = form?.mode === 'create' ? form.columnId : form?.task.columnId;
    return this.columns().find(c => c.id === columnId)?.name ?? '';
  }

  submitTask(): void {
    const form = this.taskForm();
    if (!form || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, title, swimlaneId } = this.form.getRawValue();
    const request = form.mode === 'create'
      ? this.api.createTask(this.boardId(), { columnId: form.columnId, swimlaneId: swimlaneId || null, code, title })
      : this.api.updateTask(this.boardId(), form.task, code, title);
    // El formulario se conserva si falla (Rev18 §12.4); solo se cierra al terminar bien.
    this.run(request, () => this.closeForm(), form.mode === 'create' ? 'Tarea creada.' : 'Tarea actualizada.');
  }

  // ------------------------------------------------------------------ mover y archivar

  move(task: TaskResponse, direction: MoveDirection): void {
    const target = moveTarget(task, direction, this.columns(), this.groups());
    if (!target) return;
    this.clearMessages();
    this.run(this.api.moveTask(this.boardId(), task.id, target));
  }

  archive(task: TaskResponse): void {
    if (!confirm(`¿Archivar la tarea ${task.code}? Dejara de verse en el tablero.`)) return;
    this.clearMessages();
    this.run(this.api.archiveTask(this.boardId(), task), undefined, `Tarea ${task.code} archivada.`);
  }

  // ------------------------------------------------------------------ columnas y swimlanes

  addColumn(): void {
    if (this.columnForm.invalid) return;
    this.clearMessages();
    this.run(this.api.createColumn(this.boardId(), this.columnForm.getRawValue().name.trim()), () => this.columnForm.reset());
  }

  addSwimlane(): void {
    if (this.swimlaneForm.invalid) return;
    this.clearMessages();
    this.run(this.api.createSwimlane(this.boardId(), this.swimlaneForm.getRawValue().name.trim()), () => this.swimlaneForm.reset());
  }

  /**
   * Ejecuta una escritura y recarga el tablero. No reintenta nunca un 409.
   * {@code onError} cierra el dialogo cuando lo que tiene puede estar desfasado; en ese caso se recarga siempre.
   */
  private run(request: Observable<TaskMutationResponse | unknown>, onSuccess?: () => void, message?: string,
              onError?: () => void): void {
    this.busy.set(true);
    request.subscribe({
      next: result => {
        this.busy.set(false);
        onSuccess?.();
        const wipWarning = (result as TaskMutationResponse | null)?.operation?.wipWarning;
        this.notice.set(wipWarning
          ? 'Operacion realizada, pero la columna supera su limite WIP.'
          : message ?? null);
        this.reload();
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(this.apiError.getMessage(err));
        onError?.();
        if (onError || STALE_CODES.includes(err.error?.code)) this.reload();
      }
    });
  }

  private clearMessages(): void {
    this.error.set(null);
    this.notice.set(null);
  }
}
