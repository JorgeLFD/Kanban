import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable, forkJoin } from 'rxjs';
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
import { BoardRow, MoveDirection, boardRows, groupKey, groupTasks, moveTarget } from './board-layout';

/** Formulario abierto: alta desde el + de una columna, o edicion de una tarea. */
type TaskForm = { mode: 'create'; columnId: string } | { mode: 'edit'; task: TaskResponse };

/** Codigos que indican que la vista local esta desfasada: se recarga el tablero (Rev18 §12.4). */
const STALE_CODES = ['RESOURCE_VERSION_CONFLICT', 'TASK_NOT_FOUND', 'COLUMN_NOT_FOUND', 'SWIMLANE_NOT_FOUND', 'COLUMN_ARCHIVED'];

@Component({
  selector: 'app-board-page',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './board-page.html',
  styleUrl: './board-page.scss'
})
export class BoardPageComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);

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

  ngOnInit(): void {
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

  /** Ejecuta una escritura y recarga el tablero. No reintenta nunca un 409. */
  private run(request: Observable<TaskMutationResponse | unknown>, onSuccess?: () => void, message?: string): void {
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
        if (STALE_CODES.includes(err.error?.code)) this.reload();
      }
    });
  }

  private clearMessages(): void {
    this.error.set(null);
    this.notice.set(null);
  }
}
