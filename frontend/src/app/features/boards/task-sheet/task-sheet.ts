import {
  Component, ElementRef, Injector, OnDestroy, OnInit, afterNextRender, computed, effect, inject, input, output, signal,
  untracked, viewChild
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  AssigneeResponse, BoardApiService, ColumnResponse, MemberResponse, SwimlaneResponse, TaskDeadline, TaskDetailResponse,
  TaskPriority, TaskResponse
} from '../../../core/services/board-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { ApiErrorService } from '../../../core/services/api-error.service';
import { formatDay } from '../../../shared/format-date';
import { oneLine } from '../../../shared/one-line';
import { TASK_COLORS, TaskColorOption, taskColorLabel, taskColorValue } from '../../../shared/task-colors';
import { MAX_DESCRIPTION_LENGTH, descriptionTextLength, isBlankDescription } from '../../../shared/description-text';
import { TASK_PRIORITIES, taskPriorityLabel } from '../../../shared/task-priority';
import {
  MAX_DUE_NOTE_LENGTH, deadlineInputs, formatDueLong, isOverdue, sameDeadline, toDeadline
} from '../../../shared/deadline';
import { injectNow } from '../../../shared/now';
import { MAX_ASSIGNEES } from '../../../shared/assignees';
import { initials } from '../../../shared/initials';
import type { DescriptionEditor, ToolbarState } from './description-editor';
import { DESCRIPTION_EDITOR_LOADER } from './description-editor-loader';
import { TaskCommentsComponent } from './task-comments';
import { OverlayScrollDirective } from '../../../shared/overlay-scroll';

/** Choque al guardar una parte de la ficha: la ficha ya muestra lo que guardó la otra persona. */
export const TASK_CHANGED_MESSAGE =
  'Otra persona ha cambiado esta tarea mientras la editabas. Abajo tienes lo que guardó; tus cambios no se han guardado.';

export const TASK_GONE_MESSAGE = 'La tarea ya no existe o ha sido archivada por otra persona.';

export const DISCARD_QUESTION = '¿Descartar los cambios?';

export const LINK_NOT_ALLOWED_MESSAGE = 'Solo se permiten direcciones que empiecen por http://, https:// o mailto:.';

/** Borrador de código y título: lo escrito está en el formulario; aquí, la versión del dato al empezar. */
interface TitleDraft {
  version: number;
}

/** Borrador de la nota de la fecha límite: lo escrito está en el formulario; aquí, la versión de la fecha límite. */
interface NoteDraft {
  version: number;
}

/** Borrador de la descripción: versión del dato al empezar y el HTML con que arrancó el editor. */
interface DescriptionDraft {
  version: number;
  initialHtml: string;
}

const NO_TOOLBAR: ToolbarState = { bold: false, italic: false, bulletList: false, orderedList: false, link: false };

/**
 * Ficha de una tarea (diseño técnico del Hito 3, §7). Guarda la tarea vigente (la última leída del servidor) y, aparte,
 * un borrador por cada parte que se escribe (código y título; descripción), con la versión de ese dato al empezar:
 *
 * - lo que se escribe tiene su propio «Guardar» y «Cancelar»; guardar una parte no toca las demás;
 * - lo que se elige (color, prioridad, fecha y hora, quitar la fecha, cada responsable) se guarda al momento, sin
 *   versión;
 * - al releer la tarea ({@link refresh}, con cada aviso de esa tarea), las partes sin borrador muestran el valor nuevo y
 *   las que lo tienen no cambian; si otro cambió ese mismo dato, el choque llega al guardar (409) y se cierra solo
 *   ese borrador;
 * - al cerrar con algo sin guardar se pregunta.
 *
 * Sin permiso de edición (Lector, ADMIN, tablero archivado) o abierta desde el Archivo, todo es de solo lectura.
 */
@Component({
  selector: 'app-task-sheet',
  standalone: true,
  imports: [ReactiveFormsModule, CdkTrapFocus, TaskCommentsComponent, OverlayScrollDirective],
  templateUrl: './task-sheet.html'
})
export class TaskSheetComponent implements OnInit, OnDestroy {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly fb = inject(FormBuilder);
  private readonly loadEditor = inject(DESCRIPTION_EDITOR_LOADER);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly auth = inject(AuthService);
  readonly formatDay = formatDay;
  readonly initials = initials;
  readonly maxAssignees = MAX_ASSIGNEES;
  readonly colors = TASK_COLORS;
  readonly maxDescription = MAX_DESCRIPTION_LENGTH;
  readonly priorities = TASK_PRIORITIES;
  readonly maxNote = MAX_DUE_NOTE_LENGTH;
  /** Hora que avanza sola: «Vencida» aparece cuando pasa el momento (diseño §9.3). */
  readonly now = injectNow();

  readonly boardId = input.required<string>();
  /** La tarea tal como está en el tablero (o en el Archivo); la ficha lee enseguida la tarea entera. */
  readonly task = input.required<TaskResponse>();
  readonly columns = input<ColumnResponse[]>([]);
  readonly swimlanes = input<SwimlaneResponse[]>([]);
  /** Tiene «editar tareas» en un tablero activo. */
  readonly canEdit = input(false);
  /** Abierta desde el Archivo: se lee como archivada y es siempre de solo lectura. */
  readonly archived = input(false);

  readonly closed = output<void>();
  /** Se guardó algo: el tablero se relee para que la tarjeta lo muestre. */
  readonly saved = output<void>();
  /** Error que es de la pantalla y no de la ficha: sin permiso (403) o ya no es miembro del tablero (404). */
  readonly pageError = output<HttpErrorResponse>();

  /** Tarea vigente: la última leída del servidor. */
  readonly current = signal<TaskDetailResponse | null>(null);
  /** Ya se leyó la tarea entera (con su descripción). */
  readonly loaded = signal(false);
  /** La tarea ya no existe o la archivaron con la ficha abierta: queda de solo lectura. */
  readonly gone = signal(false);
  readonly error = signal<string | null>(null);

  readonly titleDraft = signal<TitleDraft | null>(null);
  readonly titleSaving = signal(false);
  readonly descriptionDraft = signal<DescriptionDraft | null>(null);
  readonly descriptionSaving = signal(false);
  /** El editor se está descargando. */
  readonly editorLoading = signal(false);
  readonly descriptionLength = signal(0);
  readonly descriptionDirty = signal(false);
  readonly toolbar = signal<ToolbarState>(NO_TOOLBAR);
  readonly linkOpen = signal(false);
  readonly linkError = signal<string | null>(null);
  readonly colorSaving = signal(false);
  readonly prioritySaving = signal(false);
  /** Se está guardando la fecha, la hora o quitando la fecha. */
  readonly deadlineSaving = signal(false);
  readonly noteDraft = signal<NoteDraft | null>(null);
  readonly noteSaving = signal(false);
  /** La lista para elegir responsables está abierta. */
  readonly assigneesOpen = signal(false);
  /** Miembros del tablero, leídos al abrir la lista y releídos con los avisos de miembros. */
  readonly members = signal<MemberResponse[]>([]);
  readonly membersLoaded = signal(false);
  /** Se está guardando la casilla de esa persona; mientras, las casillas no se pueden tocar. */
  readonly assigneeSaving = signal<string | null>(null);

  readonly editable = computed(() => this.canEdit() && !this.archived() && !this.gone());
  readonly color = computed(() => this.current()?.color ?? null);
  readonly colorValue = computed(() => taskColorValue(this.color()));
  readonly colorLabel = computed(() => taskColorLabel(this.color()));
  readonly columnName = computed(() => this.columns().find(c => c.id === this.current()?.columnId)?.name ?? '');
  /** null si el tablero no tiene swimlanes. */
  readonly swimlaneName = computed(() => {
    if (this.swimlanes().length === 0) return null;
    return this.swimlanes().find(l => l.id === this.current()?.swimlaneId)?.name ?? 'Sin asignar';
  });
  readonly descriptionTooLong = computed(() => this.descriptionLength() > MAX_DESCRIPTION_LENGTH);
  readonly priority = computed<TaskPriority>(() => this.current()?.priority ?? 'MEDIUM');
  readonly priorityLabel = computed(() => taskPriorityLabel(this.priority()));
  readonly hasDeadline = computed(() => !!this.current()?.dueDate || !!this.current()?.dueAt);
  /** Valores de los campos de fecha y hora, en la hora del ordenador. */
  readonly deadlineFields = computed(() => {
    const task = this.current();
    return task ? deadlineInputs(task) : { date: '', time: '' };
  });
  readonly deadlineText = computed(() => {
    const task = this.current();
    return task ? formatDueLong(task) : '';
  });
  /** Una tarea archivada no se marca nunca (Hito 3 §7). */
  readonly overdue = computed(() => {
    const task = this.current();
    return !!task && !this.archived() && isOverdue(task, this.now());
  });

  readonly assignees = computed<AssigneeResponse[]>(() => this.current()?.assignees ?? []);
  readonly assigneesFull = computed(() => this.assignees().length >= MAX_ASSIGNEES);
  /**
   * Se ofrecen los miembros activos (Hito 3 §8). Uno desactivado solo sale si ya es responsable, marcado, para poder
   * quitarlo a mano.
   */
  readonly assignableMembers = computed(() => this.members().filter(m => m.active || this.isAssigned(m.userId)));

  readonly titleForm = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(64)]],
    title: ['', [Validators.required, Validators.maxLength(255)]]
  });
  readonly linkForm = this.fb.nonNullable.group({ url: [''] });
  readonly noteForm = this.fb.nonNullable.group({ note: ['', Validators.maxLength(MAX_DUE_NOTE_LENGTH)] });

  private readonly editorHost = viewChild<ElementRef<HTMLElement>>('editorHost');
  private readonly linkInput = viewChild<ElementRef<HTMLInputElement>>('linkInput');
  private readonly commentsPart = viewChild(TaskCommentsComponent);
  private readonly assigneesToggle = viewChild<ElementRef<HTMLButtonElement>>('assigneesToggle');
  private editor: DescriptionEditor | null = null;
  private destroyed = false;

  constructor() {
    // Sin permiso (se lo han quitado con la ficha abierta, o la tarea desapareció) no queda nada que guardar.
    effect(() => {
      if (!this.editable()) untracked(() => this.closeDrafts());
    });
  }

  ngOnInit(): void {
    const task = this.task();
    this.current.set({ ...task, description: null });
    this.titleForm.reset({ code: task.code, title: task.title });
    this.noteForm.reset({ note: task.dueNote ?? '' });
    this.refresh();
  }

  ngOnDestroy(): void {
    this.destroyed = true;
    this.destroyEditor();
  }

  // ------------------------------------------------------------------ leer

  /** Relee la tarea (diseño §6). Lo que tiene borrador no se toca, ni su texto ni su versión. */
  refresh(): void {
    const id = this.task().id;
    const request = this.archived() ? this.api.getArchivedTask(this.boardId(), id) : this.api.getTask(this.boardId(), id);
    request.subscribe({
      next: task => this.applyCurrent(task),
      error: (err: HttpErrorResponse) => this.readFailed(err)
    });
  }

  private applyCurrent(task: TaskDetailResponse): void {
    if (this.destroyed) return;
    this.current.set(task);
    this.loaded.set(true);
    if (!this.titleDraft()) this.titleForm.reset({ code: task.code, title: task.title });
    if (!this.noteDraft()) this.noteForm.reset({ note: task.dueNote ?? '' });
  }

  private readFailed(err: HttpErrorResponse): void {
    if (this.destroyed) return;
    if (err.status === 404 && err.error?.code === 'TASK_NOT_FOUND') {
      this.markGone();
      return;
    }
    if (this.isPageError(err)) {
      this.pageError.emit(err);
      return;
    }
    this.error.set(this.apiError.getMessage(err));
  }

  /** Aviso de comentarios de esta tarea (diseño §6): se releen los comentarios, sin tocar lo que se escribe en ellos. */
  refreshComments(): void {
    this.commentsPart()?.refresh();
  }

  markGone(): void {
    this.gone.set(true);
    this.loaded.set(true);
    this.error.set(TASK_GONE_MESSAGE);
  }

  // ------------------------------------------------------------------ código y título

  /** Al escribir en el código o el título se abre su borrador, con la versión vigente de ese dato. */
  startTitleDraft(): void {
    if (!this.editable() || this.titleDraft()) return;
    this.titleDraft.set({ version: this.current()!.titleVersion });
  }

  cancelTitle(): void {
    this.titleDraft.set(null);
    const task = this.current()!;
    this.titleForm.reset({ code: task.code, title: task.title });
  }

  /** Escape en el código o el título: con un borrador, lo cancela y no deja que la ficha se cierre. */
  titleEscape(event: Event): void {
    if (!this.titleDraft()) return;
    event.stopPropagation();
    this.cancelTitle();
  }

  /** Intro en el título guarda, como en un campo de una línea, en lugar de saltar de línea. */
  titleEnter(event: Event): void {
    event.preventDefault();
    this.saveTitle();
  }

  saveTitle(): void {
    const draft = this.titleDraft();
    if (!draft || !this.editable() || this.titleSaving()) return;
    if (this.titleForm.invalid) {
      this.titleForm.markAllAsTouched();
      return;
    }
    const code = this.titleForm.getRawValue().code;
    // El título es un cuadro de varias líneas: un salto de línea pegado se guarda como un espacio.
    const title = oneLine(this.titleForm.getRawValue().title);
    this.titleSaving.set(true);
    this.error.set(null);
    this.api.updateTask(this.boardId(), this.task().id, draft.version, code, title).subscribe({
      next: result => {
        this.titleSaving.set(false);
        this.titleDraft.set(null);
        this.applyCurrent({ ...this.current()!, ...result.task });
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.titleSaving.set(false);
        this.saveFailed(err, () => this.cancelTitle());
      }
    });
  }

  // ------------------------------------------------------------------ descripción

  /** Pulsar en la descripción: se abre su borrador y se descarga el editor. Un enlace pulsado se abre, sin editar. */
  editDescriptionFromText(event: MouseEvent): void {
    if ((event.target as HTMLElement | null)?.closest('a')) return;
    void this.startDescription();
  }

  async startDescription(): Promise<void> {
    if (!this.editable() || this.descriptionDraft() || this.editorLoading()) return;
    const version = this.current()!.descriptionVersion;
    const html = this.current()!.description;
    this.editorLoading.set(true);
    try {
      const createDescriptionEditor = await this.loadEditor();
      const host = this.editorHost()?.nativeElement;
      if (this.destroyed || !host || !this.editable()) return;
      this.editor = createDescriptionEditor(host, html, textChanged => this.editorChanged(textChanged));
      this.descriptionDraft.set({ version, initialHtml: this.editor.html() });
      this.descriptionDirty.set(false);
      this.descriptionLength.set(descriptionTextLength(this.editor.html()));
      this.toolbar.set(this.editor.state());
      this.editor.focus();
    } catch {
      this.error.set('No se ha podido cargar el editor. Inténtalo de nuevo.');
    } finally {
      this.editorLoading.set(false);
    }
  }

  private editorChanged(textChanged: boolean): void {
    if (!this.editor) return;
    this.toolbar.set(this.editor.state());
    if (!textChanged) return;
    const html = this.editor.html();
    this.descriptionLength.set(descriptionTextLength(html));
    this.descriptionDirty.set(html !== this.descriptionDraft()?.initialHtml);
  }

  cancelDescription(): void {
    this.destroyEditor();
    this.descriptionDraft.set(null);
    this.descriptionDirty.set(false);
    this.closeLink();
  }

  /** Escape dentro del editor: cancela el borrador y no deja que la ficha se cierre. */
  descriptionEscape(event: Event): void {
    if (!this.descriptionDraft()) return;
    event.stopPropagation();
    this.cancelDescription();
  }

  saveDescription(): void {
    const draft = this.descriptionDraft();
    if (!draft || !this.editor || this.descriptionSaving() || this.descriptionTooLong()) return;
    const html = this.editor.html();
    this.descriptionSaving.set(true);
    this.error.set(null);
    this.api.updateTaskDescription(this.boardId(), this.task().id, draft.version, isBlankDescription(html) ? '' : html)
      .subscribe({
        next: task => {
          this.descriptionSaving.set(false);
          this.cancelDescription();
          this.applyCurrent(task);
          this.saved.emit();
        },
        error: (err: HttpErrorResponse) => {
          this.descriptionSaving.set(false);
          this.saveFailed(err, () => this.cancelDescription());
        }
      });
  }

  // Barra de botones. Se pulsan sin quitar el foco del cuadro (mousedown con preventDefault en la plantilla).
  bold(): void { this.editor?.toggleBold(); }
  italic(): void { this.editor?.toggleItalic(); }
  bulletList(): void { this.editor?.toggleBulletList(); }
  orderedList(): void { this.editor?.toggleOrderedList(); }

  toggleLink(): void {
    if (this.linkOpen()) {
      this.closeLink();
      this.editor?.focus();
      return;
    }
    this.linkForm.reset({ url: this.editor?.currentLink() ?? '' });
    this.linkError.set(null);
    this.linkOpen.set(true);
    queueMicrotask(() => this.linkInput()?.nativeElement.focus());
  }

  applyLink(): void {
    if (!this.editor) return;
    if (!this.editor.setLink(this.linkForm.getRawValue().url)) {
      this.linkError.set(LINK_NOT_ALLOWED_MESSAGE);
      return;
    }
    this.closeLink();
  }

  removeLink(): void {
    this.editor?.unsetLink();
    this.closeLink();
  }

  /** Escape en el campo del enlace: cierra solo ese campo. */
  linkEscape(event: Event): void {
    event.stopPropagation();
    this.closeLink();
    this.editor?.focus();
  }

  private closeLink(): void {
    this.linkOpen.set(false);
    this.linkError.set(null);
  }

  private destroyEditor(): void {
    this.editor?.destroy();
    this.editor = null;
    this.toolbar.set(NO_TOOLBAR);
  }

  // ------------------------------------------------------------------ color

  /** Se guarda al elegir, sin versión: queda lo último que llega (diseño §3.1). */
  chooseColor(option: TaskColorOption): void {
    if (!this.editable() || this.colorSaving() || option.code === this.color()) return;
    const refocus = this.keepFocus();
    this.colorSaving.set(true);
    this.error.set(null);
    this.api.updateTaskColor(this.boardId(), this.task().id, option.code).subscribe({
      next: task => {
        this.colorSaving.set(false);
        this.applyCurrent(task);
        refocus('button[role="radio"][aria-checked="true"]');
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.colorSaving.set(false);
        refocus('button[role="radio"][aria-checked="true"]');
        this.saveFailed(err);
      }
    });
  }

  /** Selector de color: las flechas mueven el foco entre las muestras; Intro o espacio eligen (botón nativo). */
  colorKeydown(event: KeyboardEvent): void {
    const step = { ArrowRight: 1, ArrowDown: 1, ArrowLeft: -1, ArrowUp: -1 }[event.key];
    const home = event.key === 'Home';
    const end = event.key === 'End';
    if (step === undefined && !home && !end) return;
    event.preventDefault();
    const buttons = [...(event.currentTarget as HTMLElement).querySelectorAll<HTMLButtonElement>('button[role="radio"]')];
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    let next: number;
    if (home) next = 0;
    else if (end) next = buttons.length - 1;
    else next = (index + step! + buttons.length) % buttons.length;
    buttons.forEach((b, i) => (b.tabIndex = i === next ? 0 : -1));
    buttons[next]?.focus();
  }

  isColor(option: TaskColorOption): boolean {
    return option.code === this.color();
  }

  swatchValue(option: TaskColorOption): string {
    return `var(${option.cssVar})`;
  }

  // ------------------------------------------------------------------ prioridad

  /** Se guarda al elegir, sin versión: queda lo último que llega (diseño §3.1). */
  choosePriority(event: Event): void {
    const select = event.target as HTMLSelectElement;
    const priority = select.value as TaskPriority;
    if (!this.editable() || this.prioritySaving() || priority === this.priority()) return;
    const refocus = this.keepFocus();
    this.prioritySaving.set(true);
    this.error.set(null);
    this.api.updateTaskPriority(this.boardId(), this.task().id, priority).subscribe({
      next: task => {
        this.prioritySaving.set(false);
        this.applyCurrent(task);
        refocus('#task-priority');
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.prioritySaving.set(false);
        // El selector vuelve a lo que hay guardado.
        select.value = this.priority();
        refocus('#task-priority');
        this.saveFailed(err);
      }
    });
  }

  // ------------------------------------------------------------------ responsables (unidad 3-3)

  isAssigned(userId: string): boolean {
    return this.assignees().some(a => a.userId === userId);
  }

  isSelf(member: MemberResponse): boolean {
    return member.userId === this.auth.user()?.id;
  }

  /** El botón abre o cierra la lista de miembros, con una casilla cada uno. */
  toggleAssignees(): void {
    if (this.assigneesOpen()) {
      this.assigneesOpen.set(false);
      return;
    }
    if (!this.editable()) return;
    this.assigneesOpen.set(true);
    this.loadMembers();
  }

  /** Escape con la lista abierta: la cierra, devuelve el foco al botón y no deja que la ficha se cierre. */
  assigneesEscape(event: Event): void {
    if (!this.assigneesOpen()) return;
    event.stopPropagation();
    this.assigneesOpen.set(false);
    this.assigneesToggle()?.nativeElement.focus();
  }

  /** Aviso de miembros (alguien entra, sale o lo retiran): con la lista abierta, se relee. */
  membersChanged(): void {
    if (this.assigneesOpen()) this.loadMembers();
  }

  private loadMembers(): void {
    this.api.listMembers(this.boardId()).subscribe({
      next: members => {
        if (this.destroyed) return;
        this.members.set(members);
        this.membersLoaded.set(true);
      },
      error: (err: HttpErrorResponse) => {
        if (this.destroyed) return;
        if (this.isPageError(err)) this.pageError.emit(err);
        else this.error.set(this.apiError.getMessage(err));
      }
    });
  }

  /**
   * Marcar o desmarcar a alguien se guarda al momento y sin versión (diseño §3.1): dos personas que asignan a la vez a
   * gente distinta no se pisan. Mientras va la petición, las casillas quedan desactivadas.
   */
  toggleAssignee(member: MemberResponse, event: Event): void {
    const checkbox = event.target as HTMLInputElement;
    const assign = checkbox.checked;
    if (!this.editable() || this.assigneeSaving() !== null || assign === this.isAssigned(member.userId)) {
      checkbox.checked = this.isAssigned(member.userId);
      return;
    }
    const refocus = this.keepFocus();
    const target = `#assignee-${member.userId}`;
    this.assigneeSaving.set(member.userId);
    this.error.set(null);
    const request = assign
      ? this.api.assignTask(this.boardId(), this.task().id, member.userId)
      : this.api.unassignTask(this.boardId(), this.task().id, member.userId);
    request.subscribe({
      next: task => {
        this.assigneeSaving.set(null);
        this.applyCurrent(task);
        refocus(target);
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.assigneeSaving.set(null);
        // La casilla vuelve a lo que hay guardado.
        checkbox.checked = this.isAssigned(member.userId);
        refocus(target);
        const code = err.error?.code;
        if (code === 'MEMBER_NOT_FOUND' || code === 'MEMBER_INACTIVE' || code === 'TASK_ASSIGNEE_LIMIT') {
          // Otro lo retiró del tablero, lo desactivaron o completó los 10 entretanto: se relee todo.
          this.loadMembers();
          this.refresh();
        }
        this.saveFailed(err);
      }
    });
  }

  // ------------------------------------------------------------------ fecha límite

  /**
   * Fecha u hora elegidas (diseño §9.3): se guardan al momento y sin versión. Mientras se teclea un año (0002, 0020…)
   * o con la fecha a medio borrar, la fecha no está completa y no se manda nada: quitarla es «Quitar fecha», para no
   * perder la nota por borrar un número. La hora vacía es «sin hora».
   */
  chooseDeadline(dateInput: HTMLInputElement, timeInput: HTMLInputElement): void {
    if (!this.editable() || this.deadlineSaving()) return;
    const deadline = toDeadline(dateInput.value, timeInput.value);
    if (!deadline || sameDeadline(this.current()!, deadline)) return;
    this.sendDeadline(this.api.updateTaskDeadline(this.boardId(), this.task().id, deadline), deadline,
      () => this.resetDeadlineInputs(dateInput, timeInput));
  }

  /** Al salir de la fecha a medio escribir o borrar, vuelve a la guardada. */
  restoreDeadlineDate(dateInput: HTMLInputElement): void {
    if (this.deadlineSaving() || toDeadline(dateInput.value, '') !== null) return;
    dateInput.value = this.deadlineFields().date;
  }

  private resetDeadlineInputs(dateInput: HTMLInputElement, timeInput: HTMLInputElement): void {
    dateInput.value = this.deadlineFields().date;
    timeInput.value = this.deadlineFields().time;
  }

  /** Quita la fecha, la hora y la nota (Hito 3 §7). */
  clearDeadline(): void {
    if (!this.editable() || this.deadlineSaving() || !this.hasDeadline()) return;
    this.sendDeadline(this.api.clearTaskDeadline(this.boardId(), this.task().id), null, () => undefined);
  }

  private sendDeadline(request: Observable<TaskDetailResponse>, deadline: TaskDeadline | null, resetInputs: () => void): void {
    const before = this.current()!.deadlineVersion;
    // Tras «Quitar fecha» el botón desaparece: el foco va a la fecha, que sigue ahí.
    const refocus = this.keepFocus();
    const target = deadline === null ? '#task-due-date' : null;
    this.deadlineSaving.set(true);
    this.error.set(null);
    request.subscribe({
      next: task => {
        this.deadlineSaving.set(false);
        const draft = this.noteDraft();
        if (deadline === null) {
          // Sin fecha no hay nota: lo que se estaba escribiendo se va con ella.
          this.cancelNote();
        } else if (draft?.version === before && task.deadlineVersion === before + 1) {
          // Solo cambió la fecha, y la cambió quien escribe la nota: la nota no debe chocar consigo misma.
          this.noteDraft.set({ version: task.deadlineVersion });
        }
        this.applyCurrent(task);
        refocus(target);
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.deadlineSaving.set(false);
        // Los campos vuelven a lo que hay guardado.
        resetInputs();
        refocus(null);
        this.saveFailed(err);
      }
    });
  }

  /** Al escribir en la nota se abre su borrador, con la versión vigente de la fecha límite. */
  startNoteDraft(): void {
    if (!this.editable() || this.noteDraft()) return;
    this.noteDraft.set({ version: this.current()!.deadlineVersion });
  }

  cancelNote(): void {
    this.noteDraft.set(null);
    this.noteForm.reset({ note: this.current()?.dueNote ?? '' });
  }

  /** Escape en la nota: con un borrador, lo cancela y no deja que la ficha se cierre. */
  noteEscape(event: Event): void {
    if (!this.noteDraft()) return;
    event.stopPropagation();
    this.cancelNote();
  }

  saveNote(): void {
    const draft = this.noteDraft();
    if (!draft || !this.editable() || this.noteSaving() || this.noteForm.invalid) return;
    this.noteSaving.set(true);
    this.error.set(null);
    this.api.updateTaskDueNote(this.boardId(), this.task().id, draft.version, this.noteForm.getRawValue().note.trim())
      .subscribe({
        next: task => {
          this.noteSaving.set(false);
          this.noteDraft.set(null);
          this.applyCurrent(task);
          this.saved.emit();
        },
        error: (err: HttpErrorResponse) => {
          this.noteSaving.set(false);
          this.saveFailed(err, () => this.cancelNote());
        }
      });
  }

  /**
   * Mientras se guarda algo que se elige, su control queda desactivado y el navegador le quita el foco (se iría a la
   * página: Escape ya no cerraría la ficha y con el teclado habría que empezar de nuevo). Devuelve la función que, al
   * acabar y ya repintada la ficha, devuelve el foco al control que lo tenía, o al que indique el selector, si el
   * foco no se ha ido a otro sitio entretanto.
   */
  private keepFocus(): (selector: string | null) => void {
    const sheet = this.host.nativeElement;
    const before = document.activeElement as HTMLElement | null;
    const hadFocus = !!before && sheet.contains(before);
    return selector => {
      if (!hadFocus) return;
      afterNextRender(() => {
        const now = document.activeElement;
        if (now && now !== document.body && now !== before && sheet.contains(now)) return;
        const target = (selector ? sheet.querySelector<HTMLElement>(selector) : null)
          ?? (before && sheet.contains(before) ? before : null);
        target?.focus();
      }, { injector: this.injector });
    };
  }

  // ------------------------------------------------------------------ cerrar

  /** Hay algún texto escrito y sin guardar. */
  hasUnsavedChanges(): boolean {
    return (this.titleDraft() !== null && this.titleChanged()) || (this.descriptionDraft() !== null && this.descriptionDirty())
      || (this.noteDraft() !== null && this.noteForm.getRawValue().note.trim() !== (this.current()?.dueNote ?? ''))
      || (this.commentsPart()?.hasUnsavedChanges() ?? false);
  }

  private titleChanged(): boolean {
    const task = this.current()!;
    const { code, title } = this.titleForm.getRawValue();
    return code !== task.code || title !== task.title;
  }

  /** ×, Escape o pulsar fuera. Con algo sin guardar, se pregunta; si se responde que no, todo sigue igual. */
  requestClose(): void {
    if (this.hasUnsavedChanges() && !confirm(DISCARD_QUESTION)) return;
    this.closeDrafts();
    this.closed.emit();
  }

  private closeDrafts(): void {
    this.assigneesOpen.set(false);
    if (this.titleDraft()) this.cancelTitle();
    if (this.descriptionDraft() || this.editor) this.cancelDescription();
    if (this.noteDraft()) this.cancelNote();
    this.commentsPart()?.closeDrafts();
  }

  // ------------------------------------------------------------------ errores

  /**
   * Una parte no se pudo guardar. Choque (409 de versión): se relee la tarea, se cierra solo ese borrador y se avisa.
   * La tarea ya no existe: la ficha lo dice y queda de solo lectura. Lo demás, el aviso dentro de la ficha.
   */
  private saveFailed(err: HttpErrorResponse, closeDraft?: () => void): void {
    if (this.isPageError(err)) {
      this.pageError.emit(err);
      return;
    }
    const code = err.error?.code;
    if (code === 'TASK_NOT_FOUND') {
      this.markGone();
      return;
    }
    if (code === 'RESOURCE_VERSION_CONFLICT') {
      closeDraft?.();
      this.error.set(TASK_CHANGED_MESSAGE);
      this.refresh();
      return;
    }
    this.error.set(this.apiError.getMessage(err));
  }

  private isPageError(err: HttpErrorResponse): boolean {
    return err.status === 403 || (err.status === 404 && err.error?.code === 'BOARD_NOT_FOUND')
      || err.error?.code === 'BOARD_ARCHIVED';
  }
}
