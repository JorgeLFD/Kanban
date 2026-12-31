import { TestBed } from '@angular/core/testing';
import { Component, signal, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Subject, of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { BoardApiService, CommentResponse } from '../../../core/services/board-api.service';
import {
  COMMENT_CHANGED_MESSAGE, COMMENT_GONE_MESSAGE, DELETE_COMMENT_QUESTION, MAX_COMMENT_LENGTH, TaskCommentsComponent
} from './task-comments';

/** Comentarios de la ficha (Hito 3 §9; diseño §5 y §6; plan de pruebas de 3-4; criterios 7, 8 y 9). */

function comment(id: string, overrides: Partial<CommentResponse> = {}): CommentResponse {
  return {
    id, authorId: 'luis', authorName: 'Luis Pérez', authorActive: true, body: `Texto ${id}`,
    createdAt: '2026-12-03T10:15:00Z', editedAt: null, version: 0, mine: false, ...overrides
  };
}

function error(status: number, code: string): HttpErrorResponse {
  return new HttpErrorResponse({ status, error: { code, message: code } });
}

@Component({
  standalone: true,
  imports: [TaskCommentsComponent],
  template: `
    <div (keydown.escape)="escapes = escapes + 1">
      <app-task-comments boardId="b" taskId="K-1" [canComment]="canComment()"
                         (changed)="changed = changed + 1" (gone)="gone = gone + 1" (pageError)="pageErrors = pageErrors + 1" />
    </div>`
})
class HostComponent {
  readonly canComment = signal(true);
  changed = 0;
  gone = 0;
  pageErrors = 0;
  /** Escape que llegó a la ficha (la cerraría). */
  escapes = 0;
  readonly comments = viewChild(TaskCommentsComponent);
}

describe('TaskCommentsComponent', () => {
  const listComments = vi.fn();
  const createComment = vi.fn();
  const updateComment = vi.fn();
  const deleteComment = vi.fn();
  let confirmSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.clearAllMocks();
    listComments.mockReturnValue(of([
      comment('c2', { authorName: 'Ana', authorId: 'ana', mine: true, createdAt: '2026-12-12T08:00:00Z' }),
      comment('c1')
    ]));
    confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  afterEach(() => confirmSpy.mockRestore());

  async function create(setup: (host: HostComponent) => void = () => undefined) {
    const api: Partial<BoardApiService> = { listComments, createComment, updateComment, deleteComment };
    await TestBed.configureTestingModule({
      imports: [HostComponent],
      providers: [{ provide: BoardApiService, useValue: api }]
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    setup(fixture.componentInstance);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      host: fixture.componentInstance,
      part: () => fixture.componentInstance.comments()!,
      el,
      q: <T extends Element = HTMLElement>(selector: string) => el.querySelector(selector) as T | null,
      all: (selector: string) => [...el.querySelectorAll(selector)] as HTMLElement[],
      render: () => fixture.detectChanges()
    };
  }

  function type(input: HTMLTextAreaElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function key(target: HTMLElement, key: string, init: KeyboardEventInit = {}): KeyboardEvent {
    const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init });
    target.dispatchEvent(event);
    return event;
  }

  function buttons(li: HTMLElement): string[] {
    return [...li.querySelectorAll('button')].map(b => b.textContent!.trim());
  }

  describe('lista', () => {
    it('lee los comentarios de la tarea y los muestra con autor, iniciales y fecha, en el orden del servidor', async () => {
      const t = await create();
      expect(listComments).toHaveBeenCalledWith('b', 'K-1');
      const items = t.all('.comment');
      expect(items).toHaveLength(2);
      expect(items[0].querySelector('.comment-author')!.textContent!.trim()).toBe('Ana');
      expect(items[0].querySelector('.comment-avatar')!.textContent!.trim()).toBe('A');
      expect(items[0].querySelector('.comment-date')!.textContent!.trim()).toBe('12 dic 2026');
      expect(items[1].querySelector('.comment-author')!.textContent!.trim()).toBe('Luis Pérez');
      expect(items[1].querySelector('.comment-avatar')!.textContent!.trim()).toBe('LP');
      expect(items[1].querySelector('.comment-body')!.textContent).toBe('Texto c1');
      expect(t.q('#task-comments-label')!.textContent).toContain('Comentarios');
      expect(t.q('.comment-count')!.textContent!.trim()).toBe('2');
    });

    it('un comentario editado dice «Editado» con la fecha de la edición; la fecha y la hora completas, al pasar el ratón', async () => {
      listComments.mockReturnValue(of([
        comment('c1', { createdAt: '2026-12-03T10:15:00Z', editedAt: '2026-12-12T16:40:00Z' }),
        comment('c0', { createdAt: '2026-12-01T09:05:00Z' })
      ]));
      const t = await create();
      const [edited, plain] = t.all('.comment-date');
      expect(edited.textContent!.trim()).toBe('Editado 12 dic 2026');
      expect(edited.getAttribute('datetime')).toBe('2026-12-12T16:40:00Z');
      expect(edited.title).toMatch(/^Escrito el 3 dic 2026, \d\d:\d\d · editado el 12 dic 2026, \d\d:\d\d$/);
      expect(plain.textContent!.trim()).toBe('1 dic 2026');
      expect(plain.title).toMatch(/^Escrito el 1 dic 2026, \d\d:\d\d$/);
    });

    it('el texto se pinta como texto, con sus saltos de línea, y nunca como HTML', async () => {
      listComments.mockReturnValue(of([comment('c1', { body: 'Línea uno\nLínea <b>dos</b><img src=x onerror="alert(1)">' })]));
      const t = await create();
      const body = t.q('.comment-body')!;
      expect(body.textContent).toBe('Línea uno\nLínea <b>dos</b><img src=x onerror="alert(1)">');
      expect(body.querySelector('b, img')).toBeNull();
    });

    it('un autor desactivado sigue con su nombre y se marca', async () => {
      listComments.mockReturnValue(of([comment('c1', { authorActive: false })]));
      const t = await create();
      expect(t.q('.comment-author')!.textContent!.replace(/\s+/g, ' ').trim()).toBe('Luis Pérez · desactivado');
    });

    it('sin comentarios lo dice, sin número junto al título', async () => {
      listComments.mockReturnValue(of([]));
      const t = await create();
      expect(t.q('.comment-empty')!.textContent!.trim()).toBe('Todavía no hay comentarios.');
      expect(t.q('.comment-count')).toBeNull();
    });

    it('refresh relee la lista sin tocar lo que se está escribiendo', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'A medias');
      t.render();
      listComments.mockReturnValue(of([comment('c3', { body: 'De otro' }), comment('c2'), comment('c1')]));
      t.part().refresh();
      t.render();
      expect(t.all('.comment')).toHaveLength(3);
      expect(t.q<HTMLTextAreaElement>('#comment-new')!.value).toBe('A medias');
    });
  });

  describe('permisos (criterios 7 y 8)', () => {
    it('Editar y Borrar solo en los propios', async () => {
      const t = await create();
      const [mine, other] = t.all('.comment');
      expect(buttons(mine)).toEqual(['Editar', 'Borrar']);
      expect(buttons(other)).toEqual([]);
    });

    it('sin «editar tareas» (Lector, ADMIN, archivada) se leen pero no hay cuadro ni botones, tampoco en los propios', async () => {
      const t = await create(host => host.canComment.set(false));
      expect(t.all('.comment')).toHaveLength(2);
      expect(t.q('#comment-new')).toBeNull();
      expect(t.q('.comment-composer')).toBeNull();
      expect(t.all('.comment button')).toHaveLength(0);
    });

    it('si le quitan el permiso con un texto a medias, se cierra lo que escribía', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'A medias');
      t.part().startEdit(t.part().comments()[0]);
      t.render();
      t.host.canComment.set(false);
      t.render();
      expect(t.part().hasUnsavedChanges()).toBe(false);
      expect(t.q('.comment-edit')).toBeNull();
    });
  });

  describe('escribir', () => {
    it('Comentar aparece al escribir, manda el texto recortado y lo pone arriba', async () => {
      const t = await create();
      expect(t.q('.comment-composer .btn-primary')).toBeNull();
      createComment.mockReturnValue(of(comment('c3', { body: 'Nuevo', mine: true, authorName: 'Ana' })));
      type(t.q<HTMLTextAreaElement>('#comment-new')!, '  Nuevo\n');
      t.render();
      t.q<HTMLButtonElement>('.comment-composer .btn-primary')!.click();
      t.render();
      expect(createComment).toHaveBeenCalledWith('b', 'K-1', 'Nuevo');
      expect(t.all('.comment')[0].querySelector('.comment-body')!.textContent).toBe('Nuevo');
      expect(t.q<HTMLTextAreaElement>('#comment-new')!.value).toBe('');
      expect(t.q('.comment-composer .btn-primary')).toBeNull();
      expect(t.host.changed).toBe(1);
    });

    it('Intro salta de línea; Ctrl+Intro publica', async () => {
      const t = await create();
      createComment.mockReturnValue(of(comment('c3', { mine: true })));
      const box = t.q<HTMLTextAreaElement>('#comment-new')!;
      type(box, 'Hola');
      t.render();
      key(box, 'Enter');
      expect(createComment).not.toHaveBeenCalled();
      key(box, 'Enter', { ctrlKey: true });
      expect(createComment).toHaveBeenCalledTimes(1);
    });

    it('solo espacios no se publica; más de 5 000 caracteres se avisa y Comentar queda desactivado', async () => {
      const t = await create();
      const box = t.q<HTMLTextAreaElement>('#comment-new')!;
      type(box, '   \n ');
      t.render();
      expect(t.q('.comment-composer .btn-primary')).toBeNull();
      t.part().post();
      expect(createComment).not.toHaveBeenCalled();

      type(box, ' ' + 'x'.repeat(MAX_COMMENT_LENGTH) + ' ');
      t.render();
      expect(t.q<HTMLButtonElement>('.comment-composer .btn-primary')!.disabled).toBe(false);
      type(box, 'x'.repeat(MAX_COMMENT_LENGTH + 1));
      t.render();
      expect(t.q<HTMLButtonElement>('.comment-composer .btn-primary')!.disabled).toBe(true);
      expect(t.q('#comment-new-error')!.textContent).toContain('5001 caracteres; el máximo es 5000');
      expect(box.getAttribute('aria-invalid')).toBe('true');
      t.part().post();
      expect(createComment).not.toHaveBeenCalled();
    });

    it('mientras se envía no se puede enviar otra vez', async () => {
      const pending = new Subject<CommentResponse>();
      createComment.mockReturnValue(pending);
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Uno');
      t.part().post();
      t.part().post();
      expect(createComment).toHaveBeenCalledTimes(1);
      pending.next(comment('c3', { mine: true }));
      pending.complete();
    });

    it('Escape con texto lo borra sin cerrar la ficha; vacío, deja que se cierre', async () => {
      const t = await create();
      const box = t.q<HTMLTextAreaElement>('#comment-new')!;
      type(box, 'Algo');
      t.render();
      key(box, 'Escape');
      t.render();
      expect(box.value).toBe('');
      expect(t.host.escapes).toBe(0);
      key(box, 'Escape');
      expect(t.host.escapes).toBe(1);
    });

    it('Cancelar borra lo escrito', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Algo');
      t.render();
      t.q<HTMLButtonElement>('.comment-composer .btn:not(.btn-primary)')!.click();
      t.render();
      expect(t.q<HTMLTextAreaElement>('#comment-new')!.value).toBe('');
      expect(t.part().hasUnsavedChanges()).toBe(false);
    });
  });

  describe('editar', () => {
    it('Editar abre el texto en un cuadro; Guardar manda la versión del comentario y muestra «Editado»', async () => {
      const t = await create();
      const mine = t.part().comments()[0];
      t.all('.comment')[0].querySelector<HTMLButtonElement>('#comment-edit-c2')!.click();
      t.render();
      const box = t.q<HTMLTextAreaElement>('#comment-draft-c2')!;
      expect(box.value).toBe('Texto c2');
      expect(t.all('.comment')[0].querySelector('.comment-body')).toBeNull();
      updateComment.mockReturnValue(of({ ...mine, body: 'Cambiado', version: 1, editedAt: '2026-12-13T09:00:00Z' }));
      type(box, ' Cambiado ');
      t.render();
      t.q<HTMLButtonElement>('.comment-edit .btn-primary')!.click();
      t.render();
      expect(updateComment).toHaveBeenCalledWith('b', 'K-1', mine, 'Cambiado');
      expect(t.q('.comment-edit')).toBeNull();
      expect(t.all('.comment-body')[0].textContent).toBe('Cambiado');
      expect(t.all('.comment-date')[0].textContent!.trim()).toBe('Editado 13 dic 2026');
      expect(t.host.changed).toBe(1);
    });

    it('Escape al editar cancela esa edición sin cerrar la ficha', async () => {
      const t = await create();
      t.part().startEdit(t.part().comments()[0]);
      t.render();
      const box = t.q<HTMLTextAreaElement>('#comment-draft-c2')!;
      type(box, 'Otro');
      key(box, 'Escape');
      t.render();
      expect(t.q('.comment-edit')).toBeNull();
      expect(t.all('.comment-body')[0].textContent).toBe('Texto c2');
      expect(t.host.escapes).toBe(0);
      expect(updateComment).not.toHaveBeenCalled();
    });

    it('vacío no se guarda', async () => {
      const t = await create();
      t.part().startEdit(t.part().comments()[0]);
      t.render();
      type(t.q<HTMLTextAreaElement>('#comment-draft-c2')!, '  ');
      t.render();
      expect(t.q<HTMLButtonElement>('.comment-edit .btn-primary')!.disabled).toBe(true);
      t.part().saveEdit();
      expect(updateComment).not.toHaveBeenCalled();
    });

    it('no se puede editar uno ajeno, aunque se intente a mano', async () => {
      const t = await create();
      t.part().startEdit(t.part().comments()[1]);
      t.render();
      expect(t.q('.comment-edit')).toBeNull();
    });

    it('choque (se cambió desde otra pestaña): cierra la edición, avisa y relee', async () => {
      const t = await create();
      t.part().startEdit(t.part().comments()[0]);
      t.render();
      type(t.q<HTMLTextAreaElement>('#comment-draft-c2')!, 'Mío');
      updateComment.mockReturnValue(throwError(() => error(409, 'RESOURCE_VERSION_CONFLICT')));
      listComments.mockReturnValue(of([comment('c2', { mine: true, body: 'Desde la otra pestaña', version: 1 })]));
      t.part().saveEdit();
      t.render();
      expect(t.q('.comment-edit')).toBeNull();
      expect(t.q('.comment-alert')!.textContent!.trim()).toBe(COMMENT_CHANGED_MESSAGE);
      expect(t.q('.comment-body')!.textContent).toBe('Desde la otra pestaña');
    });
  });

  describe('borrar', () => {
    it('pregunta antes y, si se confirma, desaparece del todo', async () => {
      const t = await create();
      deleteComment.mockReturnValue(of(undefined));
      const mine = t.part().comments()[0];
      t.all('.comment')[0].querySelectorAll<HTMLButtonElement>('button')[1].click();
      t.render();
      expect(confirmSpy).toHaveBeenCalledWith(DELETE_COMMENT_QUESTION);
      expect(deleteComment).toHaveBeenCalledWith('b', 'K-1', mine);
      expect(t.all('.comment')).toHaveLength(1);
      expect(t.q('.comment-count')!.textContent!.trim()).toBe('1');
      expect(t.host.changed).toBe(1);
    });

    it('si se responde que no, no se borra', async () => {
      confirmSpy.mockReturnValue(false);
      const t = await create();
      t.part().remove(t.part().comments()[0]);
      expect(deleteComment).not.toHaveBeenCalled();
      expect(t.part().comments()).toHaveLength(2);
    });

    it('si ya se había borrado, lo dice y relee', async () => {
      const t = await create();
      deleteComment.mockReturnValue(throwError(() => error(404, 'COMMENT_NOT_FOUND')));
      listComments.mockReturnValue(of([comment('c1')]));
      t.part().remove(t.part().comments()[0]);
      t.render();
      expect(t.q('.comment-alert')!.textContent!.trim()).toBe(COMMENT_GONE_MESSAGE);
      expect(t.all('.comment')).toHaveLength(1);
    });
  });

  describe('errores', () => {
    it('si la tarea ya no existe, avisa a la ficha', async () => {
      const t = await create();
      createComment.mockReturnValue(throwError(() => error(404, 'TASK_NOT_FOUND')));
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Tarde');
      t.part().post();
      expect(t.host.gone).toBe(1);
    });

    it('un 403 o un tablero que ya no existe los resuelve la pantalla', async () => {
      const t = await create();
      createComment.mockReturnValue(throwError(() => error(403, 'INSUFFICIENT_PERMISSIONS')));
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Sin permiso');
      t.part().post();
      expect(t.host.pageErrors).toBe(1);
      listComments.mockReturnValue(throwError(() => error(404, 'BOARD_NOT_FOUND')));
      t.part().refresh();
      expect(t.host.pageErrors).toBe(2);
    });
  });

  it('hay cambios sin guardar con un comentario escrito o uno propio cambiado; no al abrir la edición sin tocarla', async () => {
    const t = await create();
    expect(t.part().hasUnsavedChanges()).toBe(false);
    type(t.q<HTMLTextAreaElement>('#comment-new')!, 'x');
    expect(t.part().hasUnsavedChanges()).toBe(true);
    t.part().closeDrafts();
    expect(t.part().hasUnsavedChanges()).toBe(false);
    t.part().startEdit(t.part().comments()[0]);
    t.render();
    expect(t.part().hasUnsavedChanges()).toBe(false);
    type(t.q<HTMLTextAreaElement>('#comment-draft-c2')!, 'Cambiado');
    expect(t.part().hasUnsavedChanges()).toBe(true);
  });
});
