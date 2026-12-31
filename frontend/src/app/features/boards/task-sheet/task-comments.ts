import {
  Component, ElementRef, Injector, OnInit, afterNextRender, computed, effect, inject, input, output, signal, untracked,
  viewChild
} from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { BoardApiService, CommentResponse } from '../../../core/services/board-api.service';
import { ApiErrorService } from '../../../core/services/api-error.service';
import { formatDay, formatDayTime } from '../../../shared/format-date';
import { initials } from '../../../shared/initials';

/** Especificación del Hito 3, §9: de 1 a 5 000 caracteres, sin contar los espacios del principio y del final. */
export const MAX_COMMENT_LENGTH = 5000;

export const DELETE_COMMENT_QUESTION = '¿Borrar el comentario? Desaparecerá del todo.';

export const COMMENT_CHANGED_MESSAGE =
  'Este comentario ha cambiado mientras lo editabas (quizá desde otra pestaña). Tus cambios no se han guardado.';

export const COMMENT_GONE_MESSAGE = 'El comentario ya no existe: se había borrado.';

/** Lo que se está editando de un comentario propio: el comentario tal como estaba al empezar y el texto escrito. */
interface CommentDraft {
  comment: CommentResponse;
  body: string;
}

/**
 * Comentarios de una tarea, dentro de su ficha (especificación del Hito 3, §9; diseño técnico §5 y §6).
 *
 * - El cuadro para escribir va encima de la lista, y la lista, con el más reciente arriba.
 * - Comenta quien tiene «editar tareas» ({@link canComment}); cada autor edita y borra solo los suyos ({@code mine}).
 * - El texto se pinta siempre como texto (interpolación), con sus saltos de línea; nunca como HTML.
 * - Comentar no toca la tarea, así que no hace chocar a nadie; se relee con los avisos {@code COMMENT_*} de la tarea
 *   ({@link refresh}), sin tocar lo que se está escribiendo.
 */
@Component({
  selector: 'app-task-comments',
  standalone: true,
  templateUrl: './task-comments.html'
})
export class TaskCommentsComponent implements OnInit {
  private readonly api = inject(BoardApiService);
  private readonly apiError = inject(ApiErrorService);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  readonly maxLength = MAX_COMMENT_LENGTH;
  readonly initials = initials;

  readonly boardId = input.required<string>();
  readonly taskId = input.required<string>();
  /** Tiene «editar tareas» en un tablero activo y la tarea está activa. */
  readonly canComment = input(false);

  /** Se escribió, editó o borró un comentario: el tablero se relee para que la tarjeta muestre el número. */
  readonly changed = output<void>();
  /** La tarea ya no existe o la archivaron: la ficha lo dice y queda de solo lectura. */
  readonly gone = output<void>();
  /** Error de la pantalla y no de los comentarios: sin permiso (403) o ya no es miembro del tablero (404). */
  readonly pageError = output<HttpErrorResponse>();

  readonly comments = signal<CommentResponse[]>([]);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  readonly newBody = signal('');
  readonly posting = signal(false);
  readonly draft = signal<CommentDraft | null>(null);
  readonly draftSaving = signal(false);
  /** Comentario que se está borrando (su id). */
  readonly deleting = signal<string | null>(null);

  readonly newBlank = computed(() => this.newBody().trim() === '');
  readonly newTooLong = computed(() => this.newBody().trim().length > MAX_COMMENT_LENGTH);
  readonly draftBlank = computed(() => (this.draft()?.body ?? '').trim() === '');
  readonly draftTooLong = computed(() => (this.draft()?.body ?? '').trim().length > MAX_COMMENT_LENGTH);

  private readonly composer = viewChild<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly draftInput = viewChild<ElementRef<HTMLTextAreaElement>>('draftInput');

  constructor() {
    // Sin permiso (se lo han quitado con la ficha abierta, o la tarea desapareció) no queda nada que guardar.
    effect(() => {
      if (!this.canComment()) untracked(() => this.closeDrafts());
    });
  }

  ngOnInit(): void {
    this.refresh();
  }

  // ------------------------------------------------------------------ leer

  /** Relee los comentarios (diseño §6). Lo que se está escribiendo no se toca. */
  refresh(): void {
    this.api.listComments(this.boardId(), this.taskId()).subscribe({
      next: comments => {
        this.comments.set(comments);
        this.loaded.set(true);
      },
      error: (err: HttpErrorResponse) => this.failed(err)
    });
  }

  /** «3 dic 2026» o, si se editó, «Editado 12 dic 2026» con la fecha de la última edición (PO 14). */
  dateLabel(comment: CommentResponse): string {
    return comment.editedAt ? `Editado ${formatDay(comment.editedAt)}` : formatDay(comment.createdAt);
  }

  /** La fecha y la hora completas, al pasar el ratón. */
  dateTitle(comment: CommentResponse): string {
    const created = `Escrito el ${formatDayTime(comment.createdAt)}`;
    return comment.editedAt ? `${created} · editado el ${formatDayTime(comment.editedAt)}` : created;
  }

  // ------------------------------------------------------------------ escribir

  typeNew(event: Event): void {
    this.newBody.set((event.target as HTMLTextAreaElement).value);
  }

  post(): void {
    if (!this.canComment() || this.posting() || this.newBlank() || this.newTooLong()) return;
    this.posting.set(true);
    this.error.set(null);
    this.api.createComment(this.boardId(), this.taskId(), this.newBody().trim()).subscribe({
      next: comment => {
        this.posting.set(false);
        this.newBody.set('');
        this.comments.update(list => [comment, ...list.filter(c => c.id !== comment.id)]);
        this.changed.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.posting.set(false);
        this.failed(err);
      }
    });
  }

  /** Escape con texto en el cuadro: lo borra y no deja que la ficha se cierre. Vacío, la ficha se cierra. */
  composerEscape(event: Event): void {
    if (this.newBody() === '') return;
    event.stopPropagation();
    this.newBody.set('');
  }

  /** Ctrl+Intro (o ⌘+Intro) publica; Intro solo salta de línea. */
  composerSubmit(event: Event): void {
    event.preventDefault();
    this.post();
  }

  // ------------------------------------------------------------------ editar

  startEdit(comment: CommentResponse): void {
    if (!this.canComment() || !comment.mine) return;
    this.error.set(null);
    this.draft.set({ comment, body: comment.body });
    afterNextRender(() => {
      const input = this.draftInput()?.nativeElement;
      input?.focus();
      input?.setSelectionRange(input.value.length, input.value.length);
    }, { injector: this.injector });
  }

  typeDraft(event: Event): void {
    const value = (event.target as HTMLTextAreaElement).value;
    this.draft.update(d => (d ? { ...d, body: value } : d));
  }

  cancelEdit(): void {
    const id = this.draft()?.comment.id;
    this.draft.set(null);
    if (id) this.focusAfterRender(`#comment-edit-${id}`);
  }

  /** Escape al editar: cancela esa edición y no deja que la ficha se cierre. */
  editEscape(event: Event): void {
    event.stopPropagation();
    this.cancelEdit();
  }

  editSubmit(event: Event): void {
    event.preventDefault();
    this.saveEdit();
  }

  saveEdit(): void {
    const draft = this.draft();
    if (!draft || !this.canComment() || this.draftSaving() || this.draftBlank() || this.draftTooLong()) return;
    this.draftSaving.set(true);
    this.error.set(null);
    this.api.updateComment(this.boardId(), this.taskId(), draft.comment, draft.body.trim()).subscribe({
      next: comment => {
        this.draftSaving.set(false);
        this.comments.update(list => list.map(c => (c.id === comment.id ? comment : c)));
        this.cancelEdit();
        this.changed.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.draftSaving.set(false);
        this.failed(err, () => this.draft.set(null));
      }
    });
  }

  // ------------------------------------------------------------------ borrar

  remove(comment: CommentResponse): void {
    if (!this.canComment() || !comment.mine || this.deleting()) return;
    if (!confirm(DELETE_COMMENT_QUESTION)) return;
    this.deleting.set(comment.id);
    this.error.set(null);
    this.api.deleteComment(this.boardId(), this.taskId(), comment).subscribe({
      next: () => {
        this.deleting.set(null);
        this.comments.update(list => list.filter(c => c.id !== comment.id));
        if (this.draft()?.comment.id === comment.id) this.draft.set(null);
        // El botón pulsado ya no existe: el foco vuelve al cuadro de escribir.
        this.focusAfterRender('.comment-composer textarea');
        this.changed.emit();
      },
      error: (err: HttpErrorResponse) => {
        this.deleting.set(null);
        this.failed(err);
      }
    });
  }

  // ------------------------------------------------------------------ cerrar la ficha

  /** Hay un comentario escrito, o uno propio cambiado, sin guardar. */
  hasUnsavedChanges(): boolean {
    const draft = this.draft();
    return !this.newBlank() || (draft !== null && draft.body !== draft.comment.body);
  }

  closeDrafts(): void {
    this.newBody.set('');
    this.draft.set(null);
  }

  focusComposer(): void {
    this.composer()?.nativeElement.focus();
  }

  // ------------------------------------------------------------------ errores

  /**
   * Choque (otra pestaña del mismo autor cambió o borró el comentario): se cierra esa edición, se avisa y se relee. La
   * tarea ya no existe: lo dice la ficha. Sin permiso o fuera del tablero: lo resuelve la pantalla.
   */
  private failed(err: HttpErrorResponse, closeDraft?: () => void): void {
    const code = err.error?.code;
    if (err.status === 403 || (err.status === 404 && code === 'BOARD_NOT_FOUND') || code === 'BOARD_ARCHIVED') {
      this.pageError.emit(err);
      return;
    }
    if (code === 'TASK_NOT_FOUND') {
      this.closeDrafts();
      this.gone.emit();
      return;
    }
    if (code === 'RESOURCE_VERSION_CONFLICT' || code === 'COMMENT_NOT_FOUND') {
      closeDraft?.();
      this.error.set(code === 'COMMENT_NOT_FOUND' ? COMMENT_GONE_MESSAGE : COMMENT_CHANGED_MESSAGE);
      this.refresh();
      return;
    }
    this.error.set(this.apiError.getMessage(err));
  }

  private focusAfterRender(selector: string): void {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus(), { injector: this.injector });
  }
}
