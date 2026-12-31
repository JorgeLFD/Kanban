import {
  Component, ElementRef, OnDestroy, OnInit, computed, effect, inject, input, output, signal, untracked, viewChild
} from '@angular/core';
import { CdkTrapFocus } from '@angular/cdk/a11y';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import {
  BoardApiService, ColumnResponse, SwimlaneResponse, TaskDetailResponse, TaskResponse
} from '../../../core/services/board-api.service';
import { ApiErrorService } from '../../../core/services/api-error.service';
import { formatDay } from '../../../shared/format-date';
import { oneLine } from '../../../shared/one-line';
import { TASK_COLORS, TaskColorOption, taskColorLabel, taskColorValue } from '../../../shared/task-colors';
import { MAX_DESCRIPTION_LENGTH, descriptionTextLength, isBlankDescription } from '../../../shared/description-text';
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
 * - lo que se elige (el color) se guarda al momento, sin versión;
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
  readonly formatDay = formatDay;
  readonly colors = TASK_COLORS;
  readonly maxDescription = MAX_DESCRIPTION_LENGTH;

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

  readonly titleForm = this.fb.nonNullable.group({
    code: ['', [Validators.required, Validators.maxLength(64)]],
    title: ['', [Validators.required, Validators.maxLength(255)]]
  });
  readonly linkForm = this.fb.nonNullable.group({ url: [''] });

  private readonly editorHost = viewChild<ElementRef<HTMLElement>>('editorHost');
  private readonly linkInput = viewChild<ElementRef<HTMLInputElement>>('linkInput');
  private readonly commentsPart = viewChild(TaskCommentsComponent);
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
    this.colorSaving.set(true);
    this.error.set(null);
    this.api.updateTaskColor(this.boardId(), this.task().id, option.code).subscribe({
      next: task => {
        this.colorSaving.set(false);
        this.applyCurrent(task);
        this.saved.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.colorSaving.set(false);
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

  // ------------------------------------------------------------------ cerrar

  /** Hay algún texto escrito y sin guardar. */
  hasUnsavedChanges(): boolean {
    return (this.titleDraft() !== null && this.titleChanged()) || (this.descriptionDraft() !== null && this.descriptionDirty())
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
    if (this.titleDraft()) this.cancelTitle();
    if (this.descriptionDraft() || this.editor) this.cancelDescription();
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
