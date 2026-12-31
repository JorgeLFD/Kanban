import { ChangeDetectorRef, Component, OnInit, computed, inject, input, signal, viewChild } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { CdkDrag, CdkDragDrop, CdkDropList, CdkDropListGroup } from '@angular/cdk/drag-drop';
import { CdkScrollable } from '@angular/cdk/scrolling';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { CdkConnectedOverlay, ConnectedPosition } from '@angular/cdk/overlay';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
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
import { FlashMessageService } from '../../core/services/flash-message.service';
import { screenBreadcrumb } from '../../core/services/breadcrumb.service';
import { oneLine } from '../../shared/one-line';
import { formatDay } from '../../shared/format-date';
import { OverlayScrollDirective } from '../../shared/overlay-scroll';
import { BoardMembersComponent } from './board-members';
import {
  BoardPermission, PERMISSION_LOST_MESSAGE, can, canArchiveColumn, canDeleteColumn, canManageMembers, canRestoreBoard,
  isReadOnlyFor
} from './board-permissions';
import {
  BoardRow, MoveDirection, applyMove, boardRows, deleteColumnQuestion, deleteSwimlaneQuestion, dropTarget, groupKey, groupTasks,
  moveTarget
} from './board-layout';

/** Celda del tablero donde se puede soltar una tarjeta. */
export interface BoardCell {
  columnId: string;
  swimlaneId: string | null;
}

/** Ficha de una tarea: crear, editar o, sin permiso de edicion, solo consultarla (Lector y ADMIN). */
type TaskForm = { mode: 'create'; columnId: string } | { mode: 'edit'; task: TaskResponse } | { mode: 'view'; task: TaskResponse };
type BoardElementForm = { mode: 'column'; column: ColumnResponse } | { mode: 'swimlane'; swimlane: SwimlaneResponse }
  | { mode: 'board' };

/** Columna o swimlane que se esta creando desde un «⊕»: en que hueco ({@code position}, 0 = el primero). */
export interface InsertTarget {
  kind: 'column' | 'swimlane';
  position: number;
}

/** Codigos que indican que la vista local esta desfasada: se recarga el tablero (Rev18 §12.4). */
const STALE_CODES = ['RESOURCE_VERSION_CONFLICT', 'TASK_NOT_FOUND', 'COLUMN_NOT_FOUND', 'SWIMLANE_NOT_FOUND', 'COLUMN_ARCHIVED',
  'BOARD_ARCHIVED'];

/** Avisos de miembros (diseno 2b §5.1): ademas del tablero, se relee la lista de miembros si esta abierta. */
const MEMBER_EVENTS = ['MEMBER_ADDED', 'MEMBER_PERMISSIONS_CHANGED', 'MEMBER_REMOVED', 'MEMBER_LEFT', 'OWNERSHIP_TRANSFERRED'];

/** Choque al guardar la ficha de una tarea: la ficha ya muestra lo que guardo la otra persona. */
export const TASK_CHANGED_MESSAGE =
  'Otra persona ha cambiado esta tarea mientras la editabas. Abajo tienes lo que guardó; tus cambios no se han guardado.';

/** Se muestra en la lista de tableros al volver porque quien miraba dejo de ser miembro (especificacion 2b §6). */
export const NO_LONGER_MEMBER_MESSAGE = 'Ya no eres miembro de este tablero.';

@Component({
  selector: 'app-board-page',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, NgTemplateOutlet, CdkDropListGroup, CdkDropList, CdkDrag, CdkScrollable, CdkConnectedOverlay,
    CdkTrapFocus, BoardMembersComponent, OverlayScrollDirective],
  templateUrl: './board-page.html',
  styleUrl: './board-page.scss',
  providers: [BoardRealtimeService]
})
export class BoardPageComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  private readonly changeDetector = inject(ChangeDetectorRef);
  private readonly router = inject(Router);
  private readonly flash = inject(FlashMessageService);
  /** Ruta de la barra superior: «Tableros › nombre del tablero». */
  private readonly setBreadcrumb = screenBreadcrumb();
  readonly realtime = inject(BoardRealtimeService);
  /** Fecha corta en español para la ficha («Creada el 21 dic 2026»). */
  readonly formatDay = formatDay;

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
  /** Error al guardar la ficha de la tarea: se muestra dentro de la ficha, no en la pantalla de debajo. */
  readonly taskFormError = signal<string | null>(null);
  readonly boardElementForm = signal<BoardElementForm | null>(null);
  /** Resultado de la busqueda del tablero; null mientras no se busca. */
  readonly searchResults = signal<TaskResponse[] | null>(null);
  /** Hay una tarjeta en el aire: se muestra «Sin asignar» aunque este vacio, para poder soltarla alli. */
  readonly dragging = signal(false);
  /** Llego un aviso de cambio durante el arrastre. */
  private reloadAfterDrag = false;
  /** Hueco donde se esta creando una columna o un swimlane; null si no hay ningun cuadro abierto. */
  readonly insert = signal<InsertTarget | null>(null);
  /** Boton «⊕» pulsado: el cuadro del nombre flota junto a el y, al cerrarlo, el foco vuelve a el. */
  readonly insertOrigin = signal<HTMLElement | null>(null);
  /**
   * El cuadro se abre debajo del «⊕» y centrado en el; si no cabe, alineado por la izquierda o por la derecha, y si
   * tampoco, encima. Ademas se empuja dentro de la pantalla (cdkConnectedOverlayPush) para que no se corte en el borde.
   */
  readonly insertPositions: ConnectedPosition[] = [
    { originX: 'center', originY: 'bottom', overlayX: 'center', overlayY: 'top', offsetY: 6 },
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
    { originX: 'end', originY: 'bottom', overlayX: 'end', overlayY: 'top', offsetY: 6 },
    { originX: 'center', originY: 'top', overlayX: 'center', overlayY: 'bottom', offsetY: -6 }
  ];
  /** Dialogo de miembros abierto. */
  readonly membersOpen = signal(false);
  private readonly membersDialog = viewChild(BoardMembersComponent);
  /** Ya se salio de la pantalla (retirado o salio): no se hace nada mas con lo que llegue. */
  private gone = false;
  /** Se esta saliendo del tablero por voluntad propia. */
  private leaving = false;

  readonly groups = computed(() => groupTasks(this.tasks()));
  readonly rows = computed<BoardRow[]>(() => boardRows(this.swimlanes(), this.tasks(), this.dragging()));
  readonly sortedColumns = computed(() => [...this.columns()].sort((a, b) => a.position - b.position));
  /** Diseno 2b §6.2: cada boton con su permiso; el servidor lo vuelve a comprobar siempre. */
  readonly canEditTasks = computed(() => can(this.board(), 'TASK_EDIT'));
  readonly canMoveTasks = computed(() => can(this.board(), 'TASK_MOVE'));
  readonly canArchiveTasks = computed(() => can(this.board(), 'TASK_ARCHIVE'));
  readonly canManageColumns = computed(() => can(this.board(), 'COLUMN_MANAGE'));
  readonly canArchiveColumns = computed(() => canArchiveColumn(this.board()));
  readonly canDeleteColumns = computed(() => can(this.board(), 'COLUMN_DELETE'));
  readonly canManageSwimlanes = computed(() => can(this.board(), 'SWIMLANE_MANAGE'));
  readonly canDeleteSwimlanes = computed(() => can(this.board(), 'SWIMLANE_DELETE'));
  readonly canEditBoard = computed(() => can(this.board(), 'BOARD_EDIT'));
  readonly canArchiveBoard = computed(() => can(this.board(), 'BOARD_ARCHIVE'));
  readonly canOpenBoardSettings = computed(() => this.canEditBoard() || this.canArchiveBoard());
  readonly canRestoreBoard = computed(() => canRestoreBoard(this.board()));
  readonly canManageMembers = computed(() => canManageMembers(this.board()));
  /**
   * Flechas ← ↑ ↓ → de las tarjetas: solo con la opcion de accesibilidad «Mostrar flechas para mover tareas» de
   * «Mi cuenta» (desactivada por defecto) y con el permiso de mover. Sin ella, las tareas se mueven arrastrando.
   */
  readonly showMoveArrows = computed(() => this.canMoveTasks() && this.auth.user()?.preferences?.showMoveArrows === true);
  /** Sin ningun permiso de escritura en este tablero (Lector, archivado o ADMIN). */
  readonly readOnlyView = computed(() => isReadOnlyFor(this.board()));
  readonly sortedSwimlanes = computed(() => [...this.swimlanes()].sort((a, b) => a.position - b.position));

  readonly form = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(64)]],
    title: ['', [Validators.required, Validators.maxLength(255)]],
    swimlaneId: ['']
  });
  // Cuadro del nombre de una columna o un swimlane nuevo. Tiene que ser FormGroup: un <form> sin [formGroup] no emite
  // ngSubmit y el navegador lo envia de forma nativa, recargando la pagina.
  readonly insertForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });
  readonly columnSettingsForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(255)]],
    // <input type="number">: Angular entrega un numero, o null si el campo esta vacio (= sin limite).
    wipLimit: [null as number | null, [Validators.min(0), Validators.pattern(/^\d+$/)]],
    wipMode: ['FLEXIBLE' as 'FLEXIBLE' | 'STRICT']
  });
  readonly swimlaneSettingsForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });
  readonly boardSettingsForm = this.fb.nonNullable.group({ name: ['', [Validators.required, Validators.maxLength(255)]] });
  readonly searchForm = this.fb.nonNullable.group({ q: [''] });

  ngOnInit(): void {
    this.reload();
    this.connectRealtime();
  }

  private connectRealtime(): void {
    this.realtime.connect(this.boardId(), event => this.onBoardEvent(event), () => this.reload(), () => this.onAccessRevoked());
  }

  /** La pantalla del tablero puede pedir este permiso. */
  can(permission: BoardPermission): boolean {
    return can(this.board(), permission);
  }

  /** Eliminar columna: con tareas exige tambien eliminar tareas. */
  canDeleteColumn(column: ColumnResponse): boolean {
    return canDeleteColumn(this.board(), column);
  }

  /**
   * Alguien cambió el tablero: se relee entero por REST (Rev18 §12.2).
   *
   * No se filtran los avisos propios: el mismo usuario puede estar cambiando el tablero desde otra pestaña u otro
   * dispositivo, y esos cambios también hay que verlos. El coste es una lectura de más tras cada cambio hecho aquí.
   *
   * Un formulario abierto se conserva: si su dato quedó desfasado, al guardar el servidor responde con conflicto y la
   * pantalla avisa.
   */
  private onBoardEvent(event: BoardEvent): void {
    // Diseno 2b §5.1: los avisos de miembros cambian la lista y, si tocan a quien mira, sus permisos (que llegan con
    // el tablero). La lista se relee aunque haya una tarjeta en el aire: no esta debajo.
    if (MEMBER_EVENTS.includes(event.type)) this.membersDialog()?.reload();
    // Con una tarjeta en el aire no se repinta el tablero debajo: se relee al soltarla.
    if (this.dragging()) {
      this.reloadAfterDrag = true;
      return;
    }
    this.reload();
  }

  /**
   * El servidor cerro la conexion con 4403: quien mira ya no es miembro (diseno 2b §5.2). No se reintenta; se relee el
   * tablero. 404: se avisa y se vuelve a la lista. 200 (le han vuelto a anadir entretanto): se vuelve a conectar.
   */
  private onAccessRevoked(): void {
    // Al salir uno mismo, el servidor tambien cierra esta conexion: lo resuelve leaveBoard().
    if (this.gone || this.leaving) return;
    this.api.getBoard(this.boardId()).subscribe({
      next: () => {
        this.reload();
        this.connectRealtime();
      },
      error: (err: HttpErrorResponse) => this.handleReadError(err)
    });
  }

  /** Vuelve a la lista de tableros dejando un aviso. */
  private leaveScreen(message: string): void {
    if (this.gone) return;
    this.gone = true;
    this.realtime.disconnect();
    this.membersOpen.set(false);
    this.flash.set(message);
    void this.router.navigate(['/']);
  }

  /** Error al leer el tablero: sin sesion, al acceso; 404 con el tablero ya abierto (le han retirado), a la lista. */
  private handleReadError(err: HttpErrorResponse): void {
    // Sin sesión (p. ej. al resincronizar tras un reinicio del servidor): de vuelta al acceso.
    if (err.status === 401) {
      this.realtime.disconnect();
      this.auth.sessionExpired();
      return;
    }
    if (err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND' && this.board()) {
      this.leaveScreen(NO_LONGER_MEMBER_MESSAGE);
      return;
    }
    this.error.set(this.apiError.getMessage(err));
    this.loading.set(false);
  }

  reload(): void {
    if (this.gone) return;
    const id = this.boardId();
    forkJoin({
      board: this.api.getBoard(id),
      columns: this.api.listColumns(id),
      swimlanes: this.api.listSwimlanes(id),
      tasks: this.api.listTasks(id)
    }).subscribe({
      next: data => {
        this.board.set(data.board);
        this.setBreadcrumb([{ label: data.board.name }]);
        this.columns.set(data.columns);
        this.swimlanes.set(data.swimlanes);
        this.tasks.set(data.tasks);
        this.loading.set(false);
        if (this.searchResults() !== null) this.search();
      },
      error: (err: HttpErrorResponse) => this.handleReadError(err)
    });
  }

  // ------------------------------------------------------------------ miembros (especificacion 2b §6 y §7)

  openMembers(): void {
    this.clearMessages();
    this.membersOpen.set(true);
  }

  closeMembers(): void {
    this.membersOpen.set(false);
  }

  /** Salir del tablero (diseno 2b §4.7). El servidor cierra tambien las otras pestanas de quien sale. */
  leaveBoard(): void {
    const name = this.board()?.name ?? '';
    this.leaving = true;
    this.busy.set(true);
    this.api.leaveBoard(this.boardId()).subscribe({
      next: () => {
        this.busy.set(false);
        this.leaveScreen(`Has salido del tablero «${name}».`);
      },
      error: (err: HttpErrorResponse) => {
        this.leaving = false;
        this.busy.set(false);
        this.closeMembers();
        this.error.set(this.apiError.getMessage(err));
        this.reload();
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

  // ------------------------------------------------------------------ busqueda (especificacion §8.1)

  /** Busca por codigo o titulo entre las tareas activas; con el campo vacio, cierra los resultados. */
  search(): void {
    const q = this.searchForm.getRawValue().q.trim();
    if (!q) {
      this.searchResults.set(null);
      return;
    }
    this.api.searchTasks(this.boardId(), q).subscribe({
      next: tasks => this.searchResults.set(tasks),
      error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
    });
  }

  clearSearch(): void {
    this.searchForm.reset({ q: '' });
    this.searchResults.set(null);
  }

  /** Ubicacion de un resultado: columna y swimlane, o «Sin asignar». */
  location(task: TaskResponse): string {
    const column = this.columns().find(c => c.id === task.columnId)?.name ?? '';
    const lane = task.swimlaneId ? this.swimlanes().find(l => l.id === task.swimlaneId)?.name : null;
    return `${column} · ${lane ?? 'Sin asignar'}`;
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

  /** Pulsar una tarjeta: con permiso se edita; sin el (Lector, ADMIN, tablero archivado), se consulta. */
  openTask(task: TaskResponse): void {
    if (this.canEditTasks()) {
      this.openEdit(task);
      return;
    }
    this.form.reset({ code: task.code, title: task.title, swimlaneId: task.swimlaneId ?? '' });
    this.taskForm.set({ mode: 'view', task });
    this.clearMessages();
  }

  closeForm(): void {
    this.taskForm.set(null);
    this.taskFormError.set(null);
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

  openBoardSettings(): void {
    this.boardSettingsForm.reset({ name: this.board()?.name ?? '' });
    this.boardElementForm.set({ mode: 'board' });
    this.clearMessages();
  }

  submitBoardSettings(): void {
    const board = this.board();
    if (!board || this.boardSettingsForm.invalid) {
      this.boardSettingsForm.markAllAsTouched();
      return;
    }
    const name = this.boardSettingsForm.getRawValue().name.trim();
    this.clearMessages();
    if (name === board.name) {
      this.closeBoardElementForm();
      return;
    }
    this.run(this.api.updateBoard(board, name), () => this.closeBoardElementForm(), 'Tablero renombrado.',
      () => this.closeBoardElementForm());
  }

  archiveBoard(): void {
    const board = this.board();
    if (!board || !confirm(`¿Archivar el tablero ${board.name}? Quedara en solo lectura hasta que lo restaures.`)) return;
    this.clearMessages();
    this.run(this.api.archiveBoard(board), () => this.closeBoardElementForm(), 'Tablero archivado: ahora es de solo lectura.',
      () => this.closeBoardElementForm());
  }

  restoreBoard(): void {
    const board = this.board();
    if (!board) return;
    this.clearMessages();
    this.run(this.api.restoreBoard(board), undefined, 'Tablero restaurado.');
  }

  /** Posicion de la columna o swimlane abierto en el dialogo, y cuantos hay, para los botones de orden. */
  elementIndex(): { index: number; count: number } {
    const current = this.boardElementForm();
    if (current?.mode === 'column') {
      return { index: this.sortedColumns().findIndex(c => c.id === current.column.id), count: this.sortedColumns().length };
    }
    if (current?.mode === 'swimlane') {
      return { index: this.sortedSwimlanes().findIndex(l => l.id === current.swimlane.id), count: this.sortedSwimlanes().length };
    }
    return { index: -1, count: 0 };
  }

  /** Mueve una posicion la columna o el swimlane del dialogo. Se cierra el dialogo: su version deja de valer. */
  moveElement(step: -1 | 1): void {
    const current = this.boardElementForm();
    const { index, count } = this.elementIndex();
    const position = index + step;
    if (!current || current.mode === 'board' || index < 0 || position < 0 || position >= count) return;
    this.clearMessages();
    const request = current.mode === 'column'
      ? this.api.reorderColumn(this.boardId(), current.column, position)
      : this.api.reorderSwimlane(this.boardId(), current.swimlane, position);
    this.run(request, () => this.closeBoardElementForm(), undefined, () => this.closeBoardElementForm());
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

  /** Rev18 §6.7 y ADR-001 D4: se confirma con el recuento; si cambio entretanto, el servidor rechaza y se recarga. */
  deleteColumn(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'column') return;
    const column = current.column;
    if (!confirm(deleteColumnQuestion(column))) return;
    this.clearMessages();
    this.run(this.api.deleteColumn(this.boardId(), column), () => this.closeBoardElementForm(), `Columna ${column.name} eliminada.`,
      () => this.closeBoardElementForm());
  }

  deleteSwimlane(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'swimlane') return;
    const swimlane = current.swimlane;
    if (!confirm(deleteSwimlaneQuestion(swimlane))) return;
    this.clearMessages();
    this.run(this.api.deleteSwimlane(this.boardId(), swimlane), () => this.closeBoardElementForm(),
      `Swimlane ${swimlane.name} eliminado.`, () => this.closeBoardElementForm());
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

  /** Swimlane de la tarea consultada o editada. */
  formSwimlaneName(): string {
    const form = this.taskForm();
    if (!form || form.mode === 'create') return '';
    return this.swimlanes().find(l => l.id === form.task.swimlaneId)?.name ?? 'Sin asignar';
  }

  submitTask(): void {
    const form = this.taskForm();
    if (!form || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (form.mode === 'view') return;
    const { code, swimlaneId } = this.form.getRawValue();
    // El titulo de la ficha es un cuadro de varias lineas: un salto de linea pegado se guarda como un espacio.
    const title = oneLine(this.form.getRawValue().title);
    const request = form.mode === 'create'
      ? this.api.createTask(this.boardId(), { columnId: form.columnId, swimlaneId: swimlaneId || null, code, title })
      : this.api.updateTask(this.boardId(), form.task, code, title);
    this.taskFormError.set(null);
    // Rev18 §12.4: si falla, la ficha sigue abierta con el aviso dentro y sin reintentar. Si otra persona cambio la
    // tarea antes, la ficha se rellena con lo que guardo esa persona (y su version), para decidir sobre el dato vigente.
    this.run(request, () => this.closeForm(), form.mode === 'create' ? 'Tarea creada.' : 'Tarea actualizada.',
      undefined, err => this.taskSaveFailed(form, err));
  }

  /**
   * Intro en el titulo de la ficha guarda, como en un campo de una linea, en lugar de saltar de linea. En una ficha de
   * solo lectura submitTask() no envia nada.
   */
  titleEnter(event: Event): void {
    event.preventDefault();
    this.submitTask();
  }

  /** La ficha de la tarea no se pudo guardar: aviso dentro de la ficha y, si el dato cambio, el dato vigente. */
  private taskSaveFailed(form: TaskForm, err: HttpErrorResponse): void {
    if (err.status === 403 || (err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND')) return;
    this.error.set(null);
    this.taskFormError.set(this.apiError.getMessage(err));
    if (form.mode !== 'edit') return;
    if (err.error?.code === 'TASK_NOT_FOUND') {
      this.taskFormError.set('La tarea ya no existe o ha sido archivada por otra persona.');
      this.taskForm.set({ mode: 'view', task: form.task });
      return;
    }
    if (err.error?.code !== 'RESOURCE_VERSION_CONFLICT') return;
    this.api.getTask(this.boardId(), form.task.id).subscribe({
      next: current => {
        if (this.taskForm() !== form) return;
        this.taskForm.set({ mode: 'edit', task: current });
        this.form.reset({ code: current.code, title: current.title, swimlaneId: current.swimlaneId ?? '' });
        this.taskFormError.set(TASK_CHANGED_MESSAGE);
      },
      error: () => {
        if (this.taskForm() !== form) return;
        this.taskFormError.set('La tarea ya no existe o ha sido archivada por otra persona.');
        this.taskForm.set({ mode: 'view', task: form.task });
      }
    });
  }

  // ------------------------------------------------------------------ mover y archivar

  move(task: TaskResponse, direction: MoveDirection): void {
    const target = moveTarget(task, direction, this.columns(), this.groups());
    if (!target) return;
    this.clearMessages();
    this.run(this.api.moveTask(this.boardId(), task.id, target));
  }

  // ------------------------------------------------------------------ arrastrar (especificacion §11)

  /**
   * Empieza un arrastre. La fila «Sin asignar» se pinta aqui mismo, de forma sincrona: el CDK reune las celdas donde se
   * puede soltar justo despues de este evento, y una fila que apareciera mas tarde no contaria como destino.
   */
  dragStarted(): void {
    this.dragging.set(true);
    this.changeDetector.detectChanges();
  }

  dragEnded(): void {
    this.dragging.set(false);
    if (!this.reloadAfterDrag) return;
    this.reloadAfterDrag = false;
    // El CDK avisa de que se solto justo despues de este evento; si eso envia un movimiento, run() ya recargara.
    queueMicrotask(() => {
      if (!this.busy()) this.reload();
    });
  }

  /**
   * Suelta una tarjeta. Se coloca enseguida donde se solto y se envia el movimiento; si el servidor lo rechaza (version
   * desfasada, WIP estricto...), no se reintenta: vuelve a su sitio, se muestra el motivo y se recarga el tablero.
   */
  drop(event: CdkDragDrop<BoardCell, BoardCell, TaskResponse>): void {
    const task = event.item.data;
    const { columnId, swimlaneId } = event.container.data;
    const target = dropTarget(task, columnId, swimlaneId, event.currentIndex, this.groups());
    if (!target || !this.canMoveTasks() || this.busy()) return;
    const before = this.tasks();
    this.tasks.set(applyMove(before, task.id, target));
    this.clearMessages();
    this.run(this.api.moveTask(this.boardId(), task.id, target), undefined, undefined, () => this.tasks.set(before));
  }

  archive(task: TaskResponse): void {
    if (!confirm(`¿Archivar la tarea ${task.code}? Dejara de verse en el tablero.`)) return;
    this.clearMessages();
    this.run(this.api.archiveTask(this.boardId(), task), undefined, `Tarea ${task.code} archivada.`);
  }

  // ------------------------------------------------------------------ crear columnas y swimlanes en el sitio

  /** Esta abierto el cuadro de ese hueco. */
  isInserting(kind: InsertTarget['kind'], position: number): boolean {
    const current = this.insert();
    return current?.kind === kind && current.position === position;
  }

  /**
   * Pulsar un «⊕»: abre el cuadro del nombre junto a ese boton para crear una columna (o un swimlane) en el hueco
   * {@code position}. Pulsar otra vez el mismo «⊕» lo cierra.
   */
  openInsert(kind: InsertTarget['kind'], position: number, event: Event): void {
    if (this.isInserting(kind, position)) {
      this.cancelInsert();
      return;
    }
    this.insertForm.reset({ name: '' });
    this.insertOrigin.set(event.currentTarget as HTMLElement);
    this.insert.set({ kind, position });
    this.clearMessages();
  }

  /** Al abrirse el cuadro, el foco va al nombre. */
  focusInsertName(): void {
    queueMicrotask(() => (document.getElementById('insert-name') as HTMLInputElement | null)?.focus());
  }

  /** Cierra el cuadro sin crear nada. Con {@code restoreFocus}, el foco vuelve al «⊕» (Cancelar y Escape). */
  cancelInsert(restoreFocus = true): void {
    if (!this.insert()) return;
    const origin = this.insertOrigin();
    this.insert.set(null);
    if (restoreFocus) origin?.focus();
  }

  /** Crea la columna o el swimlane en su hueco. El servidor desplaza los siguientes y limita la posicion al final. */
  submitInsert(): void {
    const target = this.insert();
    if (!target || this.insertForm.invalid || this.busy()) return;
    const name = this.insertForm.getRawValue().name.trim();
    if (!name) return;
    this.clearMessages();
    const request = target.kind === 'column'
      ? this.api.createColumn(this.boardId(), name, target.position)
      : this.api.createSwimlane(this.boardId(), name, target.position);
    this.run(request, () => this.insert.set(null), undefined, () => this.insert.set(null));
  }

  /**
   * Ejecuta una escritura y recarga el tablero. No reintenta nunca un 409.
   * {@code onError} cierra el dialogo cuando lo que tiene puede estar desfasado; en ese caso se recarga siempre.
   */
  private run(request: Observable<TaskMutationResponse | unknown>, onSuccess?: () => void, message?: string,
              onError?: () => void, onFailure?: (err: HttpErrorResponse) => void): void {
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
        // 403: le han quitado el permiso con la pantalla abierta (diseno 2b §6.2). Mensaje claro, sin reintento, y se
        // relee el tablero, que trae los permisos vigentes y oculta lo que ya no puede hacer.
        const forbidden = err.status === 403;
        this.error.set(forbidden ? PERMISSION_LOST_MESSAGE : this.apiError.getMessage(err));
        onError?.();
        if (forbidden) {
          this.closeForm();
          this.closeBoardElementForm();
          this.insert.set(null);
        }
        // 404 del tablero: le han retirado; la relectura lo confirma y vuelve a la lista.
        const removed = err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND';
        if (forbidden || removed || onError || STALE_CODES.includes(err.error?.code)) this.reload();
        onFailure?.(err);
      }
    });
  }

  private clearMessages(): void {
    this.error.set(null);
    this.notice.set(null);
  }
}
