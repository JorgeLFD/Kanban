import { TestBed } from '@angular/core/testing';
import { Component, signal, viewChild } from '@angular/core';
import { Subject, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import {
  DISCARD_QUESTION, LINK_NOT_ALLOWED_MESSAGE, TASK_CHANGED_MESSAGE, TASK_GONE_MESSAGE, TaskSheetComponent
} from './task-sheet';
import { BoardApiService, ColumnResponse, TaskDetailResponse, TaskResponse } from '../../../core/services/board-api.service';
import { DESCRIPTION_EDITOR_LOADER } from './description-editor-loader';

/** Ficha de la tarea (diseño técnico del Hito 3, §7, y plan de pruebas de 3-1; criterios 1, 2, 3 y 9). */

const COLUMN: ColumnResponse = {
  id: 'todo', boardId: 'b', name: 'Por hacer', position: 0, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null,
  version: 0, activeTaskCount: 1, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 1
};

const K1: TaskResponse = {
  id: 'K-1', boardId: 'b', columnId: 'todo', swimlaneId: null, code: 'K-1', title: 'Original', position: 0,
  archived: false, archivedAt: null, archiveOrigin: null, createdAt: '2026-12-21T09:30:00Z', updatedAt: '', version: 4,
  titleVersion: 2, descriptionVersion: 5, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
};

function detail(overrides: Partial<TaskDetailResponse> = {}): TaskDetailResponse {
  return { ...K1, description: '<p>Antes</p>', ...overrides };
}

function conflict(): HttpErrorResponse {
  return new HttpErrorResponse({ status: 409, error: { code: 'RESOURCE_VERSION_CONFLICT', message: 'Choque' } });
}

@Component({
  standalone: true,
  imports: [TaskSheetComponent],
  template: `
    @if (open()) {
      <app-task-sheet boardId="b" [task]="task" [columns]="columns" [canEdit]="canEdit()" [archived]="archived"
                      (closed)="closed = closed + 1; open.set(false)" (saved)="saved = saved + 1"
                      (pageError)="pageErrors = pageErrors + 1" />
    }`
})
class HostComponent {
  readonly open = signal(true);
  readonly canEdit = signal(true);
  archived = false;
  task = K1;
  columns = [COLUMN];
  closed = 0;
  saved = 0;
  pageErrors = 0;
  readonly sheet = viewChild(TaskSheetComponent);
}

describe('TaskSheetComponent', () => {
  const getTask = vi.fn();
  const getArchivedTask = vi.fn();
  const updateTask = vi.fn();
  const updateTaskDescription = vi.fn();
  const updateTaskColor = vi.fn();
  const listComments = vi.fn();
  const createComment = vi.fn();
  let confirmSpy: ReturnType<typeof vi.spyOn>;
  /** Editor de mentira que da la carga del editor: el de verdad (ProseMirror) va en description-editor.spec.ts. */
  let fake: ReturnType<typeof fakeEditor>;

  beforeEach(() => {
    vi.clearAllMocks();
    getTask.mockReturnValue(of(detail()));
    getArchivedTask.mockReturnValue(of(detail({ archived: true, color: 'TEAL' })));
    listComments.mockReturnValue(of([]));
    confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    fake = fakeEditor();
  });

  afterEach(() => confirmSpy.mockRestore());

  async function create(setup: (host: HostComponent) => void = () => undefined) {
    const api: Partial<BoardApiService> = {
      getTask, getArchivedTask, updateTask, updateTaskDescription, updateTaskColor, listComments, createComment
    };
    await TestBed.configureTestingModule({
      imports: [HostComponent],
      providers: [
        { provide: BoardApiService, useValue: api },
        { provide: DESCRIPTION_EDITOR_LOADER, useValue: () => Promise.resolve(fake.factory) }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    setup(fixture.componentInstance);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return {
      fixture,
      host: fixture.componentInstance,
      sheet: () => fixture.componentInstance.sheet()!,
      el,
      q: <T extends Element = HTMLElement>(selector: string) => el.querySelector(selector) as T | null,
      render: () => fixture.detectChanges()
    };
  }

  function type(input: HTMLInputElement | HTMLTextAreaElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  /** Abre la descripción con el editor de mentira de esta prueba. */
  async function openDescription(t: Awaited<ReturnType<typeof create>>) {
    await t.sheet().startDescription();
    t.render();
    return fake;
  }

  describe('al abrir', () => {
    it('lee la tarea entera y muestra su descripción con formato bajo el título', async () => {
      const t = await create();
      expect(getTask).toHaveBeenCalledWith('b', 'K-1');
      expect(t.q('.description-view')!.innerHTML).toBe('<p>Antes</p>');
      expect(t.q<HTMLInputElement>('#task-code')!.value).toBe('K-1');
      expect(t.q('.task-sheet-column')!.textContent!.trim()).toBe('Columna: Por hacer');
      expect(t.q('.task-sheet-created')!.textContent!.trim()).toBe('Creada el 21 dic 2026');
      // Nada se está escribiendo: no hay botones de Guardar.
      expect(t.q('.sheet-part-actions')).toBeNull();
    });

    it('el foco entra en la ficha sin caer en el código (en el móvil no saca el teclado)', async () => {
      // jsdom no mide nada y la CDK no mueve ahí el foco (se ha visto en el navegador): se comprueba la marca.
      const t = await create();
      const heading = t.q('#task-form-title')!;
      expect(heading.hasAttribute('cdkfocusinitial')).toBe(true);
      expect(heading.getAttribute('tabindex')).toBe('-1');
      expect(t.el.querySelectorAll('[cdkfocusinitial]')).toHaveLength(1);
    });

    it('los enlaces se pintan con su dirección y se abren en otra pestaña', async () => {
      getTask.mockReturnValue(of(detail({
        description: '<p><a href="https://example.com" rel="noopener noreferrer nofollow" target="_blank">web</a></p>'
      })));
      const t = await create();
      const link = t.q<HTMLAnchorElement>('.description-view a')!;
      expect(link.getAttribute('href')).toBe('https://example.com');
      expect(link.getAttribute('target')).toBe('_blank');
      expect(link.getAttribute('rel')).toBe('noopener noreferrer nofollow');
      // Pulsar el enlace no abre el editor.
      link.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
      await Promise.resolve();
      expect(t.sheet().descriptionDraft()).toBeNull();
      expect(t.sheet().editorLoading()).toBe(false);
    });

    it('sin descripción ofrece «Añadir una descripción»', async () => {
      getTask.mockReturnValue(of(detail({ description: null })));
      const t = await create();
      expect(t.q('.description-add')!.textContent!.trim()).toBe('Añadir una descripción');
      expect(t.q('.description-view')).toBeNull();
    });

    it('la descripción se pinta limpia: Angular quita lo peligroso aunque llegara del servidor', async () => {
      getTask.mockReturnValue(of(detail({ description: '<p>Hola<img src=x onerror="alert(1)"><a href="javascript:alert(1)">x</a></p>' })));
      const t = await create();
      const view = t.q('.description-view')!;
      expect(view.querySelector('img[onerror]')).toBeNull();
      // Angular deja el enlace marcado como «unsafe:», que el navegador no abre.
      expect(view.querySelector('a')!.getAttribute('href')).toBe('unsafe:javascript:alert(1)');
    });
  });

  describe('color (se guarda al elegir)', () => {
    it('la barrita superior lleva el color de la tarea y gris claro sin color; el fondo no se tiñe', async () => {
      const t = await create();
      const dialog = t.q('.task-sheet')!;
      expect(dialog.style.getPropertyValue('--color-task')).toBe('var(--task-color-none)');
      updateTaskColor.mockReturnValue(of(detail({ color: 'PURPLE' })));
      t.q<HTMLButtonElement>('button[aria-label="Morado"]')!.click();
      t.render();
      expect(updateTaskColor).toHaveBeenCalledWith('b', 'K-1', 'PURPLE');
      expect(dialog.style.getPropertyValue('--color-task')).toBe('var(--task-color-purple)');
      expect(dialog.style.backgroundColor).toBe('');
      expect(t.host.saved).toBe(1);
    });

    it('9 muestras con su nombre en un grupo de radio; la elegida está marcada y es la única en el tabulador', async () => {
      getTask.mockReturnValue(of(detail({ color: 'GREEN' })));
      const t = await create();
      const group = t.q('[role="radiogroup"]')!;
      expect(group.getAttribute('aria-labelledby')).toBe('task-color-label');
      const swatches = [...group.querySelectorAll<HTMLButtonElement>('button[role="radio"]')];
      expect(swatches.map(b => b.getAttribute('aria-label'))).toEqual(
        ['Sin color', 'Rojo', 'Naranja', 'Amarillo', 'Verde', 'Turquesa', 'Azul', 'Morado', 'Rosa']);
      expect(swatches.filter(b => b.getAttribute('aria-checked') === 'true').map(b => b.title)).toEqual(['Verde']);
      expect(swatches.filter(b => b.tabIndex === 0).map(b => b.title)).toEqual(['Verde']);
    });

    it('con las flechas se mueve entre las muestras, e Inicio y Fin van a la primera y la última', async () => {
      const t = await create();
      const group = t.q('[role="radiogroup"]')!;
      const swatches = [...group.querySelectorAll<HTMLButtonElement>('button[role="radio"]')];
      swatches[0].focus();
      group.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
      expect(document.activeElement).toBe(swatches[1]);
      group.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowLeft', bubbles: true }));
      group.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowLeft', bubbles: true }));
      expect(document.activeElement).toBe(swatches[8]);
      group.dispatchEvent(new KeyboardEvent('keydown', { key: 'Home', bubbles: true }));
      expect(document.activeElement).toBe(swatches[0]);
      expect(updateTaskColor).not.toHaveBeenCalled();
    });

    it('elegir el color que ya tiene no envía nada, y mientras va la petición no se puede elegir otro', async () => {
      const pending = new Subject<TaskDetailResponse>();
      updateTaskColor.mockReturnValue(pending);
      const t = await create();
      t.q<HTMLButtonElement>('button[aria-label="Sin color"]')!.click();
      expect(updateTaskColor).not.toHaveBeenCalled();
      t.q<HTMLButtonElement>('button[aria-label="Rojo"]')!.click();
      t.render();
      expect(t.q<HTMLButtonElement>('button[aria-label="Azul"]')!.disabled).toBe(true);
      t.sheet().chooseColor({ code: 'BLUE', label: 'Azul', cssVar: '--task-color-blue' });
      expect(updateTaskColor).toHaveBeenCalledTimes(1);
      pending.next(detail({ color: 'RED' }));
      t.render();
      expect(t.q<HTMLButtonElement>('button[aria-label="Azul"]')!.disabled).toBe(false);
    });

    it('elegir el color no toca el título que se está escribiendo', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'A medias');
      updateTaskColor.mockReturnValue(of(detail({ color: 'RED', title: 'Original' })));
      t.q<HTMLButtonElement>('button[aria-label="Rojo"]')!.click();
      t.render();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('A medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });
  });

  describe('código y título (con su «Guardar»)', () => {
    it('al escribir aparecen Guardar y Cancelar; Guardar manda la versión del título al empezar', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Nuevo título');
      t.render();
      expect(t.q('.sheet-part .sheet-part-actions')).not.toBeNull();
      updateTask.mockReturnValue(of({ task: { ...K1, title: 'Nuevo título', titleVersion: 3 }, operation: {} }));
      t.q<HTMLButtonElement>('.sheet-part button[type="submit"]')!.click();
      t.render();
      expect(updateTask).toHaveBeenCalledWith('b', 'K-1', 2, 'K-1', 'Nuevo título');
      expect(t.sheet().titleDraft()).toBeNull();
      expect(t.sheet().current()!.titleVersion).toBe(3);
      // Guardar el título no cierra la ficha ni toca la descripción.
      expect(t.host.closed).toBe(0);
      expect(t.q('.description-view')!.innerHTML).toBe('<p>Antes</p>');
    });

    it('Intro en el título guarda; un salto de línea pegado se guarda como un espacio', async () => {
      const t = await create();
      const title = t.q<HTMLTextAreaElement>('#task-title')!;
      type(title, 'Primera\r\n  segunda');
      updateTask.mockReturnValue(of({ task: K1, operation: {} }));
      const enter = new KeyboardEvent('keydown', { key: 'Enter', cancelable: true });
      title.dispatchEvent(enter);
      expect(enter.defaultPrevented).toBe(true);
      expect(updateTask).toHaveBeenCalledWith('b', 'K-1', 2, 'K-1', 'Primera segunda');
    });

    it('Cancelar vuelve a lo que había', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Otro');
      t.render();
      [...t.el.querySelectorAll<HTMLButtonElement>('.sheet-part button')].find(b => b.textContent!.trim() === 'Cancelar')!.click();
      t.render();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Original');
      expect(t.q('.sheet-part .sheet-part-actions')).toBeNull();
    });

    it('choque: relee, cierra solo el borrador del título, avisa y deja abierto el de la descripción', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p>Mía, a medias</p>');
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Versión de Bea');
      updateTask.mockReturnValue(throwError(() => conflict()));
      getTask.mockReturnValue(of(detail({ title: 'Versión del PO', titleVersion: 3 })));
      t.sheet().saveTitle();
      t.render();

      expect(t.q('[role="alert"]')!.textContent!.trim()).toBe(TASK_CHANGED_MESSAGE);
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Versión del PO');
      expect(t.sheet().titleDraft()).toBeNull();
      expect(t.sheet().descriptionDraft()).toEqual({ version: 5, initialHtml: '<p>Antes</p>' });
      expect(fake.destroyed).toBe(false);

      // Al volver a escribir y guardar, va la versión vigente.
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Otra vez');
      updateTask.mockReturnValue(of({ task: { ...K1, titleVersion: 4 }, operation: {} }));
      t.sheet().saveTitle();
      expect(updateTask).toHaveBeenLastCalledWith('b', 'K-1', 3, 'K-1', 'Otra vez');
    });

    it('si la tarea ya no existe, la ficha lo dice y queda de solo lectura', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'X');
      updateTask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 404, error: { code: 'TASK_NOT_FOUND' } })));
      t.sheet().saveTitle();
      t.render();
      expect(t.q('[role="alert"]')!.textContent!.trim()).toBe(TASK_GONE_MESSAGE);
      expect(t.q<HTMLTextAreaElement>('#task-title')!.readOnly).toBe(true);
      expect(t.q('.color-picker')).toBeNull();
      expect(t.q('.sheet-part-actions')).toBeNull();
    });

    it('un 403 no se queda en la ficha: lo resuelve la pantalla', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'X');
      updateTask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403, error: { code: 'INSUFFICIENT_PERMISSIONS' } })));
      t.sheet().saveTitle();
      expect(t.host.pageErrors).toBe(1);
      expect(t.sheet().error()).toBeNull();
    });
  });

  describe('descripción (con su «Guardar»)', () => {
    it('Guardar manda el HTML con la versión de la descripción al empezar y no toca el título escrito', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Título a medias');
      const fake = await openDescription(t);
      expect(t.q('.description-toolbar[role="toolbar"]')).not.toBeNull();
      fake.type('<p><strong>Nueva</strong></p>');
      t.render();
      updateTaskDescription.mockReturnValue(of(detail({ description: '<p><strong>Nueva</strong></p>', descriptionVersion: 6 })));
      saveDescriptionButton(t).click();
      t.render();
      expect(updateTaskDescription).toHaveBeenCalledWith('b', 'K-1', 5, '<p><strong>Nueva</strong></p>');
      expect(fake.destroyed).toBe(true);
      expect(t.q('.description-view')!.innerHTML).toBe('<p><strong>Nueva</strong></p>');
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Título a medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });

    it('un cuadro sin texto se guarda como «sin descripción»', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p></p>');
      updateTaskDescription.mockReturnValue(of(detail({ description: null, descriptionVersion: 6 })));
      t.sheet().saveDescription();
      expect(updateTaskDescription).toHaveBeenCalledWith('b', 'K-1', 5, '');
    });

    it('al pasar de 10 000 caracteres se avisa y Guardar queda desactivado', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p>' + 'a'.repeat(10_000) + '</p>');
      t.render();
      expect(saveDescriptionButton(t).disabled).toBe(false);
      expect(t.q('.description-counter')!.textContent!.trim()).toBe('10000 / 10000');
      fake.type('<p>' + 'a'.repeat(10_000) + '<br>b</p>');
      t.render();
      expect(saveDescriptionButton(t).disabled).toBe(true);
      expect(t.q('.description-counter')!.textContent).toContain('el máximo es 10000');
      t.sheet().saveDescription();
      expect(updateTaskDescription).not.toHaveBeenCalled();
    });

    it('choque: relee, cierra el editor, avisa y muestra la de la otra persona', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p>Mía</p>');
      updateTaskDescription.mockReturnValue(throwError(() => conflict()));
      getTask.mockReturnValue(of(detail({ description: '<p>De Luis</p>', descriptionVersion: 6 })));
      t.sheet().saveDescription();
      t.render();
      expect(fake.destroyed).toBe(true);
      expect(t.q('[role="alert"]')!.textContent!.trim()).toBe(TASK_CHANGED_MESSAGE);
      expect(t.q('.description-view')!.innerHTML).toBe('<p>De Luis</p>');
    });

    it('un enlace con una dirección no permitida se rechaza en el campo del enlace', async () => {
      const t = await create();
      const fake = await openDescription(t);
      t.sheet().toggleLink();
      t.render();
      const url = t.q<HTMLInputElement>('#description-link-url')!;
      type(url, 'javascript:alert(1)');
      t.sheet().applyLink();
      t.render();
      expect(t.q('#description-link-error')!.textContent!.trim()).toBe(LINK_NOT_ALLOWED_MESSAGE);
      expect(fake.links).toEqual([]);
      type(url, 'https://example.com');
      t.sheet().applyLink();
      t.render();
      expect(fake.links).toEqual(['https://example.com']);
      expect(t.q('#description-link-url')).toBeNull();
    });

    it('los botones de la barra tienen su nombre y aria-pressed según dónde está el cursor', async () => {
      const t = await create();
      const fake = await openDescription(t);
      const names = [...t.el.querySelectorAll('.description-toolbar button')].map(b => b.getAttribute('aria-label'));
      expect(names).toEqual(['Negrita', 'Cursiva', 'Lista con viñetas', 'Lista numerada', 'Enlace']);
      fake.setState({ bold: true });
      t.render();
      expect(t.q('button[aria-label="Negrita"]')!.getAttribute('aria-pressed')).toBe('true');
      expect(t.q('button[aria-label="Cursiva"]')!.getAttribute('aria-pressed')).toBe('false');
      t.q<HTMLButtonElement>('button[aria-label="Lista numerada"]')!.click();
      expect(fake.calls).toEqual(['orderedList']);
    });
  });

  describe('la ficha abierta se actualiza sola', () => {
    it('un aviso actualiza lo que no se escribe y respeta el borrador y su versión', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'Mío, a medias');
      getTask.mockReturnValue(of(detail({ title: 'De otro', titleVersion: 3, color: 'BLUE', description: '<p>Nueva de otro</p>',
        descriptionVersion: 6 })));
      t.sheet().refresh();
      t.render();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Mío, a medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
      expect(t.q('.task-sheet')!.style.getPropertyValue('--color-task')).toBe('var(--task-color-blue)');
      expect(t.q('.description-view')!.innerHTML).toBe('<p>Nueva de otro</p>');
      // Al guardar va la versión con la que se empezó: el servidor dirá si choca.
      updateTask.mockReturnValue(throwError(() => conflict()));
      t.sheet().saveTitle();
      expect(updateTask).toHaveBeenCalledWith('b', 'K-1', 2, 'K-1', 'Mío, a medias');
    });

    it('con el editor abierto, un aviso no toca lo escrito ni la versión de la descripción', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p>Escribiendo</p>');
      getTask.mockReturnValue(of(detail({ description: '<p>De otro</p>', descriptionVersion: 9, title: 'Título de otro' })));
      t.sheet().refresh();
      t.render();
      expect(fake.html()).toBe('<p>Escribiendo</p>');
      expect(t.sheet().descriptionDraft()!.version).toBe(5);
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Título de otro');
    });

    it('si la tarea desaparece con la ficha abierta, lo dice y queda de solo lectura', async () => {
      const t = await create();
      getTask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 404, error: { code: 'TASK_NOT_FOUND' } })));
      t.sheet().refresh();
      t.render();
      expect(t.q('[role="alert"]')!.textContent!.trim()).toBe(TASK_GONE_MESSAGE);
      expect(t.q('.description-edit')).toBeNull();
    });

    it('si le quitan el permiso con un texto a medias, se cierran los borradores', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'A medias');
      const fake = await openDescription(t);
      t.host.canEdit.set(false);
      t.render();
      expect(fake.destroyed).toBe(true);
      expect(t.sheet().titleDraft()).toBeNull();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('Original');
      expect(t.q('.sheet-part-actions')).toBeNull();
    });
  });

  describe('cerrar con cambios sin guardar', () => {
    it('sin cambios, ×, Escape y pulsar fuera cierran sin preguntar', async () => {
      for (const close of ['×', 'Escape', 'fuera']) {
        TestBed.resetTestingModule();
        const t = await create();
        closeBy(t, close);
        expect(confirmSpy).not.toHaveBeenCalled();
        expect(t.host.closed).toBe(1);
      }
    });

    it('con el título cambiado se pregunta; si se responde que no, sigue abierta con lo escrito', async () => {
      for (const close of ['×', 'Escape', 'fuera']) {
        TestBed.resetTestingModule();
        confirmSpy.mockClear();
        confirmSpy.mockReturnValue(false);
        const t = await create();
        type(t.q<HTMLTextAreaElement>('#task-title')!, 'A medias');
        // Escape dentro del título lo cancelaría: se cierra desde fuera del campo.
        (document.activeElement as HTMLElement | null)?.blur();
        closeBy(t, close);
        expect(confirmSpy).toHaveBeenCalledWith(DISCARD_QUESTION);
        expect(t.host.closed).toBe(0);
        expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('A medias');

        confirmSpy.mockReturnValue(true);
        closeBy(t, close);
        expect(t.host.closed).toBe(1);
      }
    });

    it('con la descripción cambiada también se pregunta; abierta pero sin cambios, no', async () => {
      confirmSpy.mockReturnValue(false);
      const t = await create();
      await openDescription(t);
      t.sheet().requestClose();
      expect(confirmSpy).not.toHaveBeenCalled();
      expect(t.host.closed).toBe(1);

      TestBed.resetTestingModule();
      const first = fake;
      fake = fakeEditor();
      const t2 = await create();
      const fake2 = await openDescription(t2);
      fake2.type('<p>Cambiada</p>');
      t2.sheet().requestClose();
      expect(confirmSpy).toHaveBeenCalledWith(DISCARD_QUESTION);
      expect(t2.host.closed).toBe(0);
      expect(fake2.destroyed).toBe(false);
      expect(first.destroyed).toBe(true);
    });

    it('con un comentario escrito y sin publicar también se pregunta; si se responde que sí, se descarta', async () => {
      confirmSpy.mockReturnValue(false);
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'A medias');
      t.render();
      closeBy(t, '×');
      expect(confirmSpy).toHaveBeenCalledWith(DISCARD_QUESTION);
      expect(t.host.closed).toBe(0);
      expect(t.q<HTMLTextAreaElement>('#comment-new')!.value).toBe('A medias');
      confirmSpy.mockReturnValue(true);
      closeBy(t, '×');
      expect(t.host.closed).toBe(1);
    });

    it('el primer Escape dentro de un texto cancela ese texto; el segundo cierra la ficha', async () => {
      const t = await create();
      const title = t.q<HTMLTextAreaElement>('#task-title')!;
      type(title, 'A medias');
      title.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      t.render();
      expect(title.value).toBe('Original');
      expect(t.host.closed).toBe(0);
      title.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      expect(t.host.closed).toBe(1);
      expect(confirmSpy).not.toHaveBeenCalled();
    });

    it('lo mismo en la descripción', async () => {
      const t = await create();
      const fake = await openDescription(t);
      fake.type('<p>Cambiada</p>');
      const editor = t.q('.description-editor')!;
      editor.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      t.render();
      expect(fake.destroyed).toBe(true);
      expect(t.host.closed).toBe(0);
      expect(t.q('.description-view')!.innerHTML).toBe('<p>Antes</p>');
      t.q('.task-sheet')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      expect(t.host.closed).toBe(1);
      expect(confirmSpy).not.toHaveBeenCalled();
    });
  });

  describe('solo lectura', () => {
    it('sin «editar tareas»: todo se ve, sin selector de color, sin editor y sin Guardar', async () => {
      getTask.mockReturnValue(of(detail({ color: 'PINK' })));
      const t = await create(host => host.canEdit.set(false));
      expect(t.q<HTMLInputElement>('#task-code')!.readOnly).toBe(true);
      expect(t.q<HTMLTextAreaElement>('#task-title')!.readOnly).toBe(true);
      expect(t.q('.color-picker')).toBeNull();
      expect(t.q('.sheet-data-value')!.textContent!.trim()).toBe('Rosa');
      expect(t.q('.description-view')!.innerHTML).toBe('<p>Antes</p>');
      expect(t.q('.description-edit, .description-add, .description-toolbar')).toBeNull();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'X');
      t.render();
      expect(t.q('.sheet-part-actions')).toBeNull();
      await t.sheet().startDescription();
      expect(t.sheet().descriptionDraft()).toBeNull();
      t.sheet().chooseColor({ code: 'RED', label: 'Rojo', cssVar: '--task-color-red' });
      expect(updateTaskColor).not.toHaveBeenCalled();
    });

    it('sin descripción y sin permiso dice «Sin descripción.»', async () => {
      getTask.mockReturnValue(of(detail({ description: null })));
      const t = await create(host => host.canEdit.set(false));
      expect(t.q('.description-empty')!.textContent!.trim()).toBe('Sin descripción.');
    });

    it('desde el Archivo lee la tarea archivada y es de solo lectura aunque se tenga permiso', async () => {
      const t = await create(host => { host.archived = true; });
      expect(getArchivedTask).toHaveBeenCalledWith('b', 'K-1');
      expect(getTask).not.toHaveBeenCalled();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.readOnly).toBe(true);
      expect(t.q('.color-picker')).toBeNull();
      expect(t.q('.sheet-data-value')!.textContent!.trim()).toBe('Turquesa');
      expect(t.q('.task-sheet')!.style.getPropertyValue('--color-task')).toBe('var(--task-color-teal)');
      expect(t.q('.description-edit')).toBeNull();
      // Comentarios: se leen de la tarea archivada, sin cuadro para escribir.
      expect(listComments).toHaveBeenCalledWith('b', 'K-1');
      expect(t.q('.sheet-comments')).not.toBeNull();
      expect(t.q('#comment-new')).toBeNull();
    });

    it('sin «editar tareas» los comentarios se leen pero no hay cuadro para escribir', async () => {
      listComments.mockReturnValue(of([{ id: 'c1', authorId: 'luis', authorName: 'Luis', authorActive: true, body: 'Hola',
        createdAt: '2026-12-03T10:00:00Z', editedAt: null, version: 0, mine: true }]));
      const t = await create(host => host.canEdit.set(false));
      expect(t.q('.comment-body')!.textContent).toBe('Hola');
      expect(t.q('#comment-new')).toBeNull();
      expect(t.el.querySelectorAll('.comment button')).toHaveLength(0);
    });
  });

  describe('comentarios (unidad 3-4)', () => {
    it('van en su apartado bajo la descripción, cuando la tarea ya se ha leído', async () => {
      const t = await create();
      const comments = t.q('app-task-comments .sheet-comments')!;
      expect(comments).not.toBeNull();
      expect(t.q('.sheet-description')!.compareDocumentPosition(comments) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(listComments).toHaveBeenCalledWith('b', 'K-1');
    });

    it('releer los comentarios no relee la tarea ni toca el título que se está escribiendo (criterio 9)', async () => {
      const t = await create();
      type(t.q<HTMLTextAreaElement>('#task-title')!, 'A medias');
      t.render();
      getTask.mockClear();
      t.sheet().refreshComments();
      t.render();
      expect(listComments).toHaveBeenCalledTimes(2);
      expect(getTask).not.toHaveBeenCalled();
      expect(t.q<HTMLTextAreaElement>('#task-title')!.value).toBe('A medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });

    it('publicar un comentario avisa al tablero para que la tarjeta muestre el número', async () => {
      const t = await create();
      createComment.mockReturnValue(of({ id: 'c1', authorId: 'u1', authorName: 'Ana', authorActive: true, body: 'Hola',
        createdAt: '2026-12-03T10:00:00Z', editedAt: null, version: 0, mine: true }));
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Hola');
      t.render();
      t.q<HTMLButtonElement>('.comment-composer .btn-primary')!.click();
      expect(t.host.saved).toBe(1);
    });

    it('si la tarea desaparece al comentar, la ficha lo dice y queda de solo lectura', async () => {
      const t = await create();
      createComment.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 404, error: { code: 'TASK_NOT_FOUND' } })));
      type(t.q<HTMLTextAreaElement>('#comment-new')!, 'Tarde');
      t.render();
      t.q<HTMLButtonElement>('.comment-composer .btn-primary')!.click();
      t.render();
      expect(t.q('.alert-error')!.textContent!.trim()).toBe(TASK_GONE_MESSAGE);
      expect(t.q('#comment-new')).toBeNull();
    });
  });

  // ------------------------------------------------------------------ ayudantes

  function saveDescriptionButton(t: Awaited<ReturnType<typeof create>>): HTMLButtonElement {
    return [...t.el.querySelectorAll<HTMLButtonElement>('.description-footer button')]
      .find(b => b.textContent!.trim() === 'Guardar')!;
  }

  function closeBy(t: Awaited<ReturnType<typeof create>>, how: string): void {
    if (how === '×') t.q<HTMLButtonElement>('button[aria-label="Cerrar la ficha"]')!.click();
    else if (how === 'Escape') t.q('.task-sheet')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    else t.q<HTMLElement>('.dialog-backdrop')!.click();
    t.render();
  }
});

/** Editor de mentira con la misma interfaz que el de Tiptap. */
function fakeEditor() {
  let html = '';
  let state = { bold: false, italic: false, bulletList: false, orderedList: false, link: false };
  let onChange: (textChanged: boolean) => void = () => undefined;
  const fake = {
    destroyed: false,
    links: [] as string[],
    calls: [] as string[],
    html: () => html,
    type(next: string) { html = next; onChange(true); },
    setState(next: Partial<typeof state>) { state = { ...state, ...next }; onChange(false); },
    factory: (_el: HTMLElement, start: string | null, changed: (textChanged: boolean) => void) => {
      html = start ?? '<p></p>';
      onChange = changed;
      return {
        html: () => html,
        state: () => state,
        toggleBold: () => fake.calls.push('bold'),
        toggleItalic: () => fake.calls.push('italic'),
        toggleBulletList: () => fake.calls.push('bulletList'),
        toggleOrderedList: () => fake.calls.push('orderedList'),
        currentLink: () => null,
        setLink: (url: string) => {
          if (!/^(https?:|mailto:)/.test(url)) return false;
          fake.links.push(url);
          return true;
        },
        unsetLink: () => fake.calls.push('unsetLink'),
        focus: () => undefined,
        destroy: () => { fake.destroyed = true; }
      };
    }
  };
  return fake;
}
