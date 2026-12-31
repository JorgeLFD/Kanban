import { ChangeDetectorRef, Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, input, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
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
import { ToastService } from '../../core/services/toast.service';
import { screenBreadcrumb } from '../../core/services/breadcrumb.service';
import { OverlayScrollDirective } from '../../shared/overlay-scroll';
import { BoardMembersComponent } from './board-members';
import { TaskSheetComponent } from './task-sheet/task-sheet';
import { taskColorValue } from '../../shared/task-colors';
import { formatDueShort, isOverdue } from '../../shared/deadline';
import { injectNow } from '../../shared/now';
import { assigneeName, assigneeNames, assigneesLabel, cardAssignees } from '../../shared/assignees';
import { initials } from '../../shared/initials';
import { showsPriorityOnCard } from '../../shared/task-priority';
import { searchMatches, searchStatus } from './board-search';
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

/** Formulario corto de «Nueva tarea»: solo código, título y swimlane (especificación del Hito 3, §3). */
interface TaskForm {
  columnId: string;
}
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

/** Avisos de comentarios (Hito 3 §6): llevan su tarea en {@code payload.taskId}. */
const COMMENT_EVENTS = new Set(['COMMENT_CREATED', 'COMMENT_UPDATED', 'COMMENT_DELETED']);

/** Aviso al volver a la lista porque quien miraba dejo de ser miembro (especificacion 2b §6). */
export const NO_LONGER_MEMBER_MESSAGE = 'Ya no eres miembro de este tablero.';

/** La operación se hizo, pero la columna queda por encima de su límite flexible: es una advertencia, no un error. */
export const WIP_WARNING_MESSAGE = 'Operación realizada, pero la columna supera su límite WIP.';

@Component({
  selector: 'app-board-page',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink, NgTemplateOutlet, CdkDropListGroup, CdkDropList, CdkDrag, CdkScrollable, CdkConnectedOverlay,
    CdkTrapFocus, BoardMembersComponent, OverlayScrollDirective, TaskSheetComponent],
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
  private readonly toast = inject(ToastService);
  /** Ruta de la barra superior: «Tableros › nombre del tablero». */
  private readonly setBreadcrumb = screenBreadcrumb();
  readonly realtime = inject(BoardRealtimeService);
  /** Barrita de color de la tarjeta (Hito 3 §5): sin color, gris claro. */
  readonly taskColorValue = taskColorValue;
  /** Fila inferior de la tarjeta (Hito 3 §6 y §7). */
  readonly isOverdue = isOverdue;
  readonly formatDueShort = formatDueShort;
  /** Hora que avanza sola cada 30 s: «Vencida» aparece cuando pasa el momento, sin recargar (diseño §9.3). */
  readonly now = injectNow();

  /**
   * La tarjeta lleva su fila inferior (Hito 3): a la izquierda, prioridad alta o urgente y fecha límite (3-2); a la
   * derecha, el número de comentarios (3-4) y los responsables (3-3). Sin nada que enseñar no se pinta.
   */
  hasCardFooter(task: TaskResponse): boolean {
    return showsPriorityOnCard(task.priority) || !!task.dueDate || !!task.dueAt || task.commentCount > 0
      || task.assignees.length > 0;
  }

  // Responsables en la tarjeta (unidad 3-3): hasta 3 círculos con las iniciales y «+N»; el nombre, al pasar el ratón.
  readonly cardAssignees = cardAssignees;
  readonly assigneeName = assigneeName;
  readonly assigneeNames = assigneeNames;
  readonly assigneesLabel = assigneesLabel;
  readonly initials = initials;

  /** «1 comentario», «3 comentarios»: para los lectores de pantalla y al pasar el ratón. */
  commentCountLabel(task: TaskResponse): string {
    return task.commentCount === 1 ? '1 comentario' : `${task.commentCount} comentarios`;
  }

  /** Parametro de ruta /boards/:boardId. */
  readonly boardId = input.required<string>();

  readonly board = signal<BoardResponse | null>(null);
  readonly columns = signal<ColumnResponse[]>([]);
  readonly swimlanes = signal<SwimlaneResponse[]>([]);
  readonly tasks = signal<TaskResponse[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly taskForm = signal<TaskForm | null>(null);
  /** Error al crear la tarea: se muestra dentro del formulario, no en la pantalla de debajo. */
  readonly taskFormError = signal<string | null>(null);
  /** Tarea con la ficha abierta (TaskSheetComponent); null si no hay ninguna. */
  readonly openedTask = signal<TaskResponse | null>(null);
  private readonly taskSheet = viewChild(TaskSheetComponent);
  readonly boardElementForm = signal<BoardElementForm | null>(null);
  /** Resultado de la busqueda del tablero; null mientras no se busca. */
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

  // ------------------------------------------------------------------ buscador (PO, 31/12/2026)
  // Marca en el tablero las tarjetas que coinciden mientras se escribe, y atenúa las demás; Intro y las flechas van de
  // una a otra, llevando el tablero hasta ella. Sin lista aparte. Busca en lo que ya está cargado (board-search.ts).

  private readonly injector = inject(Injector);
  private readonly host = inject(ElementRef<HTMLElement>);
  private readonly searchQuery = toSignal(this.searchForm.controls.q.valueChanges, { initialValue: '' });
  /**
   * Tarjetas que coinciden, en el orden en que se leen: swimlane a swimlane y, en cada uno, columna a columna de
   * arriba abajo. Sin swimlanes, columna a columna.
   */
  readonly searchHits = computed(() => {
    const columns = this.sortedColumns();
    const ordered = this.rows().flatMap(row => columns.flatMap(column => this.tasksIn(column.id, row.id)));
    return searchMatches(ordered, this.searchQuery());
  });
  readonly searching = computed(() => this.searchQuery().trim().length > 0);
  private readonly hitIds = computed(() => new Set(this.searchHits().map(t => t.id)));
  /** La que está señalada ahora («2 de 5»). */
  private readonly currentHitIndex = signal(0);
  readonly currentHit = computed(() => {
    const hits = this.searchHits();
    return hits.length ? hits[Math.min(this.currentHitIndex(), hits.length - 1)] : null;
  });
  readonly searchStatus = computed(() =>
    searchStatus(Math.min(this.currentHitIndex(), Math.max(0, this.searchHits().length - 1)), this.searchHits().length, this.searchQuery()));

  isSearchHit(task: TaskResponse): boolean {
    return this.hitIds().has(task.id);
  }

  isCurrentHit(task: TaskResponse): boolean {
    return this.currentHit()?.id === task.id;
  }

  /** Al escribir se señala la primera que coincide. */
  onSearchInput(): void {
    this.currentHitIndex.set(0);
    this.revealCurrentHit();
  }

  /** Intro o ↓: la siguiente; Mayúsculas+Intro o ↑: la anterior. Da la vuelta al llegar al final. */
  nextHit(step: 1 | -1 = 1): void {
    const total = this.searchHits().length;
    if (!total) return;
    this.currentHitIndex.update(i => (Math.min(i, total - 1) + step + total) % total);
    this.revealCurrentHit();
  }

  searchKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' || event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      this.nextHit(event.key === 'ArrowUp' || (event.key === 'Enter' && event.shiftKey) ? -1 : 1);
    } else if (event.key === 'Escape' && this.searching()) {
      event.preventDefault();
      this.clearSearch();
    }
  }

  clearSearch(): void {
    this.searchForm.reset({ q: '' });
    this.currentHitIndex.set(0);
  }

  /** Lleva el tablero (y la columna, si se desplaza por su cuenta) hasta la tarjeta señalada, sin quitar el cursor del buscador. */
  private revealCurrentHit(): void {
    afterNextRender(() => {
      const card = this.host.nativeElement.querySelector('.task-card.search-current') as HTMLElement | null;
      const smooth = !globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
      card?.scrollIntoView?.({ block: 'nearest', inline: 'nearest', behavior: smooth ? 'smooth' : 'auto' });
    }, { injector: this.injector });
  }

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
    // Saliendo del tablero, el aviso de la propia salida puede llegar antes que la respuesta: releer daría 404 y un
    // error encima de «Has salido del tablero».
    if (this.leaving || this.gone) return;
    // Diseno 2b §5.1: los avisos de miembros cambian la lista y, si tocan a quien mira, sus permisos (que llegan con
    // el tablero). La lista se relee aunque haya una tarjeta en el aire: no esta debajo.
    if (MEMBER_EVENTS.includes(event.type)) {
      this.membersDialog()?.reload();
      // Unidad 3-3: la lista para elegir responsables de la ficha abierta también cambia.
      this.taskSheet()?.membersChanged();
    }
    // Hito 3 §6: la ficha abierta relee su tarea si el aviso es de ella o de miembros (puede haber perdido el permiso).
    // Lo que se está escribiendo no se toca. Va antes del arrastre: la ficha no está debajo de la tarjeta.
    const opened = this.openedTask();
    if (opened && (event.entityId === opened.id || event.payload?.['taskId'] === opened.id || MEMBER_EVENTS.includes(event.type))) {
      this.taskSheet()?.refresh();
    }
    // Unidad 3-4: con un aviso de comentarios de esa tarea se releen también sus comentarios.
    if (opened && COMMENT_EVENTS.has(event.type) && event.payload?.['taskId'] === opened.id) {
      this.taskSheet()?.refreshComments();
    }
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
    // Los avisos viven en la raíz: este se sigue viendo en la lista de tableros.
    if (message === NO_LONGER_MEMBER_MESSAGE) this.toast.warning(message);
    else this.toast.success(message);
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
    this.toast.error(this.apiError.getMessage(err));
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
      },
      error: (err: HttpErrorResponse) => this.handleReadError(err)
    });
  }

  // ------------------------------------------------------------------ miembros (especificacion 2b §6 y §7)

  openMembers(): void {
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
        this.toast.error(this.apiError.getMessage(err));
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

  // ------------------------------------------------------------------ formulario de tarea

  openCreate(columnId: string, swimlaneId: string | null = null): void {
    this.form.reset({ code: '', title: '', swimlaneId: swimlaneId ?? '' });
    this.taskForm.set({ columnId });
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
  }

  openSwimlaneSettings(swimlane: SwimlaneResponse): void {
    this.swimlaneSettingsForm.reset({ name: swimlane.name });
    this.boardElementForm.set({ mode: 'swimlane', swimlane });
  }

  openBoardSettings(): void {
    this.boardSettingsForm.reset({ name: this.board()?.name ?? '' });
    this.boardElementForm.set({ mode: 'board' });
  }

  submitBoardSettings(): void {
    const board = this.board();
    if (!board || this.boardSettingsForm.invalid) {
      this.boardSettingsForm.markAllAsTouched();
      return;
    }
    const name = this.boardSettingsForm.getRawValue().name.trim();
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
    this.run(this.api.archiveBoard(board), () => this.closeBoardElementForm(), 'Tablero archivado: ahora es de solo lectura.',
      () => this.closeBoardElementForm());
  }

  restoreBoard(): void {
    const board = this.board();
    if (!board) return;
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
    if (!renamed && !wipChanged) {
      this.closeBoardElementForm();
      return;
    }
    // Nombre y WIP son dos endpoints distintos. Se comprueba antes el limite para no dejar el nombre cambiado
    // y el WIP rechazado; el servidor lo vuelve a comprobar bajo el lock del tablero.
    if (limit !== null && limit < column.activeTaskCount) {
      this.toast.error(`El limite no puede ser menor que las ${column.activeTaskCount} tareas activas de la columna.`);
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
    this.run(this.api.archiveColumn(this.boardId(), current.column), () => this.closeBoardElementForm(), 'Columna archivada.',
      () => this.closeBoardElementForm());
  }

  /** Rev18 §6.7 y ADR-001 D4: se confirma con el recuento; si cambio entretanto, el servidor rechaza y se recarga. */
  deleteColumn(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'column') return;
    const column = current.column;
    if (!confirm(deleteColumnQuestion(column))) return;
    this.run(this.api.deleteColumn(this.boardId(), column), () => this.closeBoardElementForm(), `Columna ${column.name} eliminada.`,
      () => this.closeBoardElementForm());
  }

  deleteSwimlane(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'swimlane') return;
    const swimlane = current.swimlane;
    if (!confirm(deleteSwimlaneQuestion(swimlane))) return;
    this.run(this.api.deleteSwimlane(this.boardId(), swimlane), () => this.closeBoardElementForm(),
      `Swimlane ${swimlane.name} eliminado.`, () => this.closeBoardElementForm());
  }

  submitSwimlaneSettings(): void {
    const current = this.boardElementForm();
    if (!current || current.mode !== 'swimlane' || this.swimlaneSettingsForm.invalid) {
      this.swimlaneSettingsForm.markAllAsTouched();
      return;
    }
    this.run(this.api.updateSwimlane(this.boardId(), current.swimlane, this.swimlaneSettingsForm.getRawValue().name.trim()),
      () => this.closeBoardElementForm(), 'Swimlane actualizado.', () => this.closeBoardElementForm());
  }

  formColumnName(): string {
    const form = this.taskForm();
    return this.columns().find(c => c.id === form?.columnId)?.name ?? '';
  }

  /** Crea la tarea con el formulario corto. Si falla, el aviso sale dentro y el formulario sigue abierto (Rev18 §12.4). */
  submitTask(): void {
    const form = this.taskForm();
    if (!form || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const { code, title, swimlaneId } = this.form.getRawValue();
    this.taskFormError.set(null);
    this.run(this.api.createTask(this.boardId(), { columnId: form.columnId, swimlaneId: swimlaneId || null, code, title }),
      () => this.closeForm(), 'Tarea creada.', undefined, err => this.createFailed(err));
  }

  /** El error de crear (p. ej. el código ya existe) se dice dentro del formulario, que sigue abierto. */
  private createFailed(err: HttpErrorResponse): boolean {
    if (err.status === 403 || (err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND')) return false;
    this.taskFormError.set(this.apiError.getMessage(err));
    return true;
  }

  // ------------------------------------------------------------------ ficha de la tarea (diseño del Hito 3, §7)

  /** Pulsar una tarjeta: abre su ficha. Sin permiso de edición (Lector, ADMIN, tablero archivado) es de solo lectura. */
  openTask(task: TaskResponse): void {
    this.openedTask.set(task);
  }

  closeTask(): void {
    this.openedTask.set(null);
  }

  /** La ficha encontró un error de la pantalla: sin permiso o ya no es miembro. Se cierra y se relee el tablero. */
  taskSheetPageError(err: HttpErrorResponse): void {
    this.closeTask();
    this.toast.error(err.status === 403 ? PERMISSION_LOST_MESSAGE : this.apiError.getMessage(err));
    this.reload();
  }

  // ------------------------------------------------------------------ mover y archivar

  move(task: TaskResponse, direction: MoveDirection): void {
    const target = moveTarget(task, direction, this.columns(), this.groups());
    if (!target) return;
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
    this.run(this.api.moveTask(this.boardId(), task.id, target), undefined, undefined, () => this.tasks.set(before));
  }

  archive(task: TaskResponse): void {
    if (!confirm(`¿Archivar la tarea ${task.code}? Dejara de verse en el tablero.`)) return;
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
    const request = target.kind === 'column'
      ? this.api.createColumn(this.boardId(), name, target.position)
      : this.api.createSwimlane(this.boardId(), name, target.position);
    this.run(request, () => this.insert.set(null), undefined, () => this.insert.set(null));
  }

  /**
   * Ejecuta una escritura y recarga el tablero. No reintenta nunca un 409.
   * {@code onError} cierra el dialogo cuando lo que tiene puede estar desfasado; en ese caso se recarga siempre.
   * {@code onFailure} devuelve true si ya ha explicado el error en su sitio: entonces no sale el aviso flotante.
   */
  private run(request: Observable<TaskMutationResponse | unknown>, onSuccess?: () => void, message?: string,
              onError?: () => void, onFailure?: (err: HttpErrorResponse) => boolean): void {
    this.busy.set(true);
    request.subscribe({
      next: result => {
        this.busy.set(false);
        onSuccess?.();
        const wipWarning = (result as TaskMutationResponse | null)?.operation?.wipWarning;
        if (wipWarning) this.toast.warning(WIP_WARNING_MESSAGE);
        else if (message) this.toast.success(message);
        this.reload();
      },
      error: (err: HttpErrorResponse) => {
        this.busy.set(false);
        // 403: le han quitado el permiso con la pantalla abierta (diseno 2b §6.2). Mensaje claro, sin reintento, y se
        // relee el tablero, que trae los permisos vigentes y oculta lo que ya no puede hacer.
        const forbidden = err.status === 403;
        // 404 del tablero: le han retirado; la relectura lo confirma y vuelve a la lista con su propio aviso.
        const removed = err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND';
        const explained = onFailure?.(err) === true;
        if (!removed && !explained) this.toast.error(forbidden ? PERMISSION_LOST_MESSAGE : this.apiError.getMessage(err));
        onError?.();
        if (forbidden) {
          this.closeForm();
          this.closeTask();
          this.closeBoardElementForm();
          this.insert.set(null);
        }
        if (forbidden || removed || onError || STALE_CODES.includes(err.error?.code)) this.reload();
      }
    });
  }
}
