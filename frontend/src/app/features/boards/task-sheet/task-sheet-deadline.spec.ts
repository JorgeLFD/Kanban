import { TestBed } from '@angular/core/testing';
import { Component, signal, viewChild } from '@angular/core';
import { Subject, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { DISCARD_QUESTION, TASK_CHANGED_MESSAGE, TaskSheetComponent } from './task-sheet';
import { BoardApiService, TaskDetailResponse, TaskResponse } from '../../../core/services/board-api.service';
import { DESCRIPTION_EDITOR_LOADER } from './description-editor-loader';
import { NOW_TICK_MS } from '../../../shared/now';

/**
 * Prioridad y fecha límite en la ficha (Hito 3 §6, §7 y §3.1; diseño §3.1, §7.2 y §9.3; plan de pruebas de 3-2;
 * criterios 1, 4, 5 y 9): lo que se elige se guarda al momento; la nota tiene su «Guardar» y choca si otro cambió la
 * fecha; la ficha abierta se actualiza sola sin tocar la nota que se escribe.
 */

const K1: TaskResponse = {
  id: 'K-1', boardId: 'b', columnId: 'todo', swimlaneId: null, code: 'K-1', title: 'Original', position: 0,
  archived: false, archivedAt: null, archiveOrigin: null, createdAt: '2026-12-21T09:30:00Z', updatedAt: '', version: 4,
  titleVersion: 2, descriptionVersion: 5, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null,
  deadlineVersion: 3, commentCount: 0, assignees: []
};

function detail(overrides: Partial<TaskDetailResponse> = {}): TaskDetailResponse {
  return { ...K1, description: null, ...overrides };
}

function conflict(): HttpErrorResponse {
  return new HttpErrorResponse({ status: 409, error: { code: 'RESOURCE_VERSION_CONFLICT', message: 'Choque' } });
}

/** Un momento en la hora del ordenador. */
function local(y: number, m: number, d: number, h = 0, min = 0): Date {
  return new Date(y, m - 1, d, h, min);
}

@Component({
  standalone: true,
  imports: [TaskSheetComponent],
  template: `
    @if (open()) {
      <app-task-sheet boardId="b" [task]="task" [canEdit]="canEdit()" [archived]="archived"
                      (closed)="closed = closed + 1; open.set(false)" (saved)="saved = saved + 1" />
    }`
})
class HostComponent {
  readonly open = signal(true);
  readonly canEdit = signal(true);
  archived = false;
  task = K1;
  closed = 0;
  saved = 0;
  readonly sheet = viewChild(TaskSheetComponent);
}

describe('TaskSheetComponent: prioridad y fecha límite', () => {
  const getTask = vi.fn();
  const getArchivedTask = vi.fn();
  const updateTaskPriority = vi.fn();
  const updateTaskDeadline = vi.fn();
  const clearTaskDeadline = vi.fn();
  const updateTaskDueNote = vi.fn();
  let confirmSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    vi.clearAllMocks();
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(local(2027, 3, 15, 12));
    getTask.mockReturnValue(of(detail()));
    getArchivedTask.mockReturnValue(of(detail({ archived: true, priority: 'URGENT', dueDate: '2020-01-01' })));
    confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
  });

  afterEach(() => {
    confirmSpy.mockRestore();
    vi.useRealTimers();
  });

  async function create(setup: (host: HostComponent) => void = () => undefined) {
    const api: Partial<BoardApiService> = {
      getTask, getArchivedTask, updateTaskPriority, updateTaskDeadline, clearTaskDeadline, updateTaskDueNote,
      listComments: () => of([])
    };
    await TestBed.configureTestingModule({
      imports: [HostComponent],
      providers: [
        { provide: BoardApiService, useValue: api },
        { provide: DESCRIPTION_EDITOR_LOADER, useValue: () => Promise.reject(new Error('sin editor')) }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    setup(fixture.componentInstance);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const q = <T extends Element = HTMLElement>(selector: string) => el.querySelector(selector) as T | null;
    return {
      fixture, host: fixture.componentInstance, sheet: () => fixture.componentInstance.sheet()!, el, q,
      render: () => fixture.detectChanges(),
      select: () => q<HTMLSelectElement>('#task-priority')!,
      date: () => q<HTMLInputElement>('#task-due-date')!,
      time: () => q<HTMLInputElement>('#task-due-time')!,
      note: () => q<HTMLInputElement>('#task-due-note')
    };
  }

  type Sheet = Awaited<ReturnType<typeof create>>;

  function choose(input: HTMLInputElement | HTMLSelectElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('change'));
  }

  function type(input: HTMLInputElement, value: string): void {
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function noteButton(t: Sheet, label: string): HTMLButtonElement | undefined {
    return [...t.el.querySelectorAll<HTMLButtonElement>('.deadline-note button')].find(b => b.textContent!.trim() === label);
  }

  function clearButton(t: Sheet): HTMLButtonElement | undefined {
    return [...t.el.querySelectorAll<HTMLButtonElement>('.deadline-row button')]
      .find(b => b.textContent!.trim() === 'Quitar fecha');
  }

  // ------------------------------------------------------------------ prioridad

  describe('prioridad (se guarda al elegir)', () => {
    it('se ve siempre, con las cuatro opciones de menos a más y la de la tarea elegida', async () => {
      const t = await create();
      const options = [...t.select().options].map(o => [o.value, o.textContent!.trim()]);
      expect(options).toEqual([['LOW', 'Baja'], ['MEDIUM', 'Media'], ['HIGH', 'Alta'], ['URGENT', 'Urgente']]);
      expect(t.select().value).toBe('MEDIUM');
      expect(t.q('label[for="task-priority"]')!.textContent!.trim()).toBe('Prioridad');
    });

    it('elegir otra la guarda al momento, sin versión, y la ficha se pone con la respuesta', async () => {
      updateTaskPriority.mockReturnValue(of(detail({ priority: 'URGENT' })));
      const t = await create();
      choose(t.select(), 'URGENT');
      t.render();
      expect(updateTaskPriority).toHaveBeenCalledWith('b', 'K-1', 'URGENT');
      expect(t.sheet().priority()).toBe('URGENT');
      expect(t.host.saved).toBe(1);
      expect(t.q('.sheet-part-actions')).toBeNull();
    });

    it('elegir la que ya tiene no envía nada; mientras va la petición, el selector está desactivado', async () => {
      const pending = new Subject<TaskDetailResponse>();
      updateTaskPriority.mockReturnValue(pending);
      const t = await create();
      choose(t.select(), 'MEDIUM');
      expect(updateTaskPriority).not.toHaveBeenCalled();
      choose(t.select(), 'HIGH');
      t.render();
      expect(t.select().disabled).toBe(true);
      choose(t.select(), 'LOW');
      expect(updateTaskPriority).toHaveBeenCalledTimes(1);
      pending.next(detail({ priority: 'HIGH' }));
      t.render();
      expect(t.select().disabled).toBe(false);
    });

    it('si falla, el selector vuelve a la guardada y avisa dentro de la ficha', async () => {
      updateTaskPriority.mockReturnValue(throwError(() =>
        new HttpErrorResponse({ status: 400, error: { code: 'VALIDATION_ERROR', message: 'Datos no válidos' } })));
      const t = await create();
      choose(t.select(), 'HIGH');
      t.render();
      expect(t.select().value).toBe('MEDIUM');
      expect(t.q('.task-sheet .alert-error')).not.toBeNull();
    });
  });

  // ------------------------------------------------------------------ fecha y hora

  describe('fecha y hora (se guardan al elegirlas)', () => {
    it('sin fecha: campo vacío, hora desactivada, sin «Quitar fecha» ni nota', async () => {
      const t = await create();
      expect(t.date().value).toBe('');
      expect(t.time().disabled).toBe(true);
      expect(clearButton(t)).toBeUndefined();
      expect(t.note()).toBeNull();
      expect(t.q('label[for="task-due-time"]')!.textContent).toBe('Hora (opcional)');
    });

    it('elegir un día lo manda sin hora', async () => {
      updateTaskDeadline.mockReturnValue(of(detail({ dueDate: '2027-04-01', deadlineVersion: 4 })));
      const t = await create();
      choose(t.date(), '2027-04-01');
      t.render();
      expect(updateTaskDeadline).toHaveBeenCalledWith('b', 'K-1', { date: '2027-04-01' });
      expect(t.date().value).toBe('2027-04-01');
      expect(t.time().disabled).toBe(false);
      expect(clearButton(t)).toBeDefined();
      expect(t.note()).not.toBeNull();
      expect(t.host.saved).toBe(1);
    });

    it('poner hora manda el instante que forman fecha y hora en la hora del ordenador', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01', deadlineVersion: 4 })));
      const at = local(2027, 4, 1, 9, 30).toISOString();
      updateTaskDeadline.mockReturnValue(of(detail({ dueAt: at, deadlineVersion: 5 })));
      const t = await create();
      choose(t.time(), '09:30');
      t.render();
      expect(updateTaskDeadline).toHaveBeenCalledWith('b', 'K-1', { at });
      expect(t.date().value).toBe('2027-04-01');
      expect(t.time().value).toBe('09:30');
    });

    it('vaciar la hora vuelve a «sin hora»', async () => {
      getTask.mockReturnValue(of(detail({ dueAt: local(2027, 4, 1, 9, 30).toISOString() })));
      updateTaskDeadline.mockReturnValue(of(detail({ dueDate: '2027-04-01' })));
      const t = await create();
      expect(t.time().value).toBe('09:30');
      choose(t.time(), '');
      expect(updateTaskDeadline).toHaveBeenCalledWith('b', 'K-1', { date: '2027-04-01' });
    });

    it('mientras se teclea el año, o con la fecha a medio borrar, no se manda nada y al salir vuelve la guardada',
      async () => {
        getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01', dueNote: 'Nota' })));
        const t = await create();
        choose(t.date(), '0002-04-01');
        choose(t.date(), '');
        expect(updateTaskDeadline).not.toHaveBeenCalled();
        expect(clearTaskDeadline).not.toHaveBeenCalled();
        t.date().dispatchEvent(new Event('blur'));
        expect(t.date().value).toBe('2027-04-01');
      });

    it('la misma fecha no envía nada; mientras va la petición, fecha, hora y «Quitar fecha» están desactivados', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01' })));
      const pending = new Subject<TaskDetailResponse>();
      updateTaskDeadline.mockReturnValue(pending);
      const t = await create();
      choose(t.date(), '2027-04-01');
      expect(updateTaskDeadline).not.toHaveBeenCalled();
      choose(t.date(), '2027-04-02');
      t.render();
      expect(t.date().disabled).toBe(true);
      expect(t.time().disabled).toBe(true);
      expect(clearButton(t)!.disabled).toBe(true);
      t.sheet().clearDeadline();
      expect(clearTaskDeadline).not.toHaveBeenCalled();
    });

    it('si falla, los campos vuelven a lo guardado', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01' })));
      updateTaskDeadline.mockReturnValue(throwError(() =>
        new HttpErrorResponse({ status: 400, error: { code: 'VALIDATION_ERROR', message: 'Datos no válidos' } })));
      const t = await create();
      choose(t.date(), '2027-04-09');
      t.render();
      expect(t.date().value).toBe('2027-04-01');
    });

    it('«Quitar fecha» quita también la hora y la nota', async () => {
      getTask.mockReturnValue(of(detail({ dueAt: local(2027, 4, 1, 9, 30).toISOString(), dueNote: 'Nota' })));
      clearTaskDeadline.mockReturnValue(of(detail({ deadlineVersion: 4 })));
      const t = await create();
      clearButton(t)!.click();
      t.render();
      expect(clearTaskDeadline).toHaveBeenCalledWith('b', 'K-1');
      expect(t.date().value).toBe('');
      expect(t.time().value).toBe('');
      expect(t.note()).toBeNull();
      expect(clearButton(t)).toBeUndefined();
    });
  });

  // ------------------------------------------------------------------ «Vencida»

  describe('«Vencida»', () => {
    it('una fecha pasada se marca en rojo con la palabra, con y sin hora', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-03-14' })));
      const t = await create();
      expect(t.q('.deadline-row .sheet-due-flag')!.textContent).toBe('Vencida');
      expect(t.date().getAttribute('aria-describedby')).toBe('task-due-overdue');

      getTask.mockReturnValue(of(detail({ dueAt: local(2027, 3, 15, 11, 59).toISOString() })));
      t.sheet().refresh();
      t.render();
      expect(t.q('.sheet-due-flag')).not.toBeNull();

      getTask.mockReturnValue(of(detail({ dueDate: '2027-03-15' })));
      t.sheet().refresh();
      t.render();
      expect(t.q('.sheet-due-flag')).toBeNull();
      expect(t.date().hasAttribute('aria-describedby')).toBe(false);
    });

    it('aparece sola al pasar el momento, con la ficha abierta', async () => {
      getTask.mockReturnValue(of(detail({ dueAt: local(2027, 3, 15, 12, 0).toISOString() })));
      vi.setSystemTime(local(2027, 3, 15, 11, 59));
      const t = await create();
      expect(t.q('.sheet-due-flag')).toBeNull();
      vi.advanceTimersByTime(2 * NOW_TICK_MS);
      t.render();
      expect(t.q('.sheet-due-flag')!.textContent).toBe('Vencida');
    });

    it('en el Archivo no se marca, aunque la fecha haya pasado', async () => {
      const t = await create(host => { host.archived = true; });
      expect(t.q('.sheet-deadline')!.textContent).toContain('1 ene 2020');
      expect(t.q('.sheet-due-flag')).toBeNull();
    });
  });

  // ------------------------------------------------------------------ nota

  describe('nota (con su «Guardar»)', () => {
    beforeEach(() => getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01', dueNote: 'Antes' }))));

    it('al escribir aparecen Guardar y Cancelar; Guardar manda la nota recortada con la versión de la fecha al empezar',
      async () => {
        updateTaskDueNote.mockReturnValue(of(detail({ dueDate: '2027-04-01', dueNote: 'Pendiente', deadlineVersion: 4 })));
        const t = await create();
        expect(t.note()!.value).toBe('Antes');
        expect(t.note()!.maxLength).toBe(100);
        expect(noteButton(t, 'Guardar')).toBeUndefined();
        type(t.note()!, '  Pendiente  ');
        t.render();
        noteButton(t, 'Guardar')!.click();
        t.render();
        expect(updateTaskDueNote).toHaveBeenCalledWith('b', 'K-1', 3, 'Pendiente');
        expect(t.sheet().noteDraft()).toBeNull();
        expect(noteButton(t, 'Guardar')).toBeUndefined();
        expect(t.note()!.value).toBe('Pendiente');
        expect(t.host.saved).toBe(1);
      });

    it('Intro guarda; Cancelar vuelve a lo que había', async () => {
      updateTaskDueNote.mockReturnValue(of(detail({ dueDate: '2027-04-01', dueNote: 'Con Intro', deadlineVersion: 4 })));
      const t = await create();
      type(t.note()!, 'Con Intro');
      t.render();
      t.q('.deadline-note')!.dispatchEvent(new Event('submit'));
      expect(updateTaskDueNote).toHaveBeenCalledWith('b', 'K-1', 3, 'Con Intro');

      type(t.note()!, 'Otra');
      t.render();
      noteButton(t, 'Cancelar')!.click();
      t.render();
      expect(t.note()!.value).toBe('Con Intro');
      expect(t.sheet().noteDraft()).toBeNull();
    });

    it('choque: relee, cierra solo el borrador de la nota, avisa y deja el título que se escribe', async () => {
      updateTaskDueNote.mockReturnValue(throwError(() => conflict()));
      const t = await create();
      const title = t.q<HTMLTextAreaElement>('#task-title')!;
      title.value = 'Título a medias';
      title.dispatchEvent(new Event('input'));
      type(t.note()!, 'Mía');
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-05', dueNote: 'De Luis', deadlineVersion: 5 })));
      t.sheet().saveNote();
      t.render();
      expect(t.sheet().noteDraft()).toBeNull();
      expect(t.note()!.value).toBe('De Luis');
      expect(t.date().value).toBe('2027-04-05');
      expect(t.q('.alert-error')!.textContent).toContain(TASK_CHANGED_MESSAGE);
      expect(title.value).toBe('Título a medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });

    it('un aviso actualiza la fecha y la prioridad, y respeta la nota que se escribe y su versión', async () => {
      const t = await create();
      type(t.note()!, 'Mía, a medias');
      getTask.mockReturnValue(of(detail({ dueDate: '2027-05-01', dueNote: 'De otro', deadlineVersion: 4, priority: 'HIGH' })));
      t.sheet().refresh();
      t.render();
      expect(t.note()!.value).toBe('Mía, a medias');
      expect(t.sheet().noteDraft()).toEqual({ version: 3 });
      expect(t.date().value).toBe('2027-05-01');
      expect(t.select().value).toBe('HIGH');
      // Al guardar va la versión con la que se empezó: el servidor dirá si choca.
      updateTaskDueNote.mockReturnValue(throwError(() => conflict()));
      t.sheet().saveNote();
      expect(updateTaskDueNote).toHaveBeenCalledWith('b', 'K-1', 3, 'Mía, a medias');
    });

    it('sin nota que escribir, un aviso pone la nota nueva', async () => {
      const t = await create();
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01', dueNote: 'Nueva de otro', deadlineVersion: 4 })));
      t.sheet().refresh();
      t.render();
      expect(t.note()!.value).toBe('Nueva de otro');
    });

    it('si quien escribe la nota cambia la fecha, su nota no choca consigo misma', async () => {
      updateTaskDeadline.mockReturnValue(of(detail({ dueDate: '2027-04-02', dueNote: 'Antes', deadlineVersion: 4 })));
      updateTaskDueNote.mockReturnValue(of(detail({ dueDate: '2027-04-02', dueNote: 'Mía', deadlineVersion: 5 })));
      const t = await create();
      type(t.note()!, 'Mía');
      choose(t.date(), '2027-04-02');
      t.render();
      expect(t.note()!.value).toBe('Mía');
      expect(t.sheet().noteDraft()).toEqual({ version: 4 });
      t.sheet().saveNote();
      expect(updateTaskDueNote).toHaveBeenCalledWith('b', 'K-1', 4, 'Mía');
    });

    it('pero si entre medias otro cambió la fecha, la nota conserva la versión de antes y chocará', async () => {
      // La respuesta sube dos versiones: hubo otro cambio además del propio.
      updateTaskDeadline.mockReturnValue(of(detail({ dueDate: '2027-04-02', deadlineVersion: 5 })));
      const t = await create();
      type(t.note()!, 'Mía');
      choose(t.date(), '2027-04-02');
      expect(t.sheet().noteDraft()).toEqual({ version: 3 });
    });

    it('«Quitar fecha» con una nota a medias la descarta', async () => {
      clearTaskDeadline.mockReturnValue(of(detail({ deadlineVersion: 4 })));
      const t = await create();
      type(t.note()!, 'A medias');
      t.render();
      clearButton(t)!.click();
      t.render();
      expect(t.sheet().noteDraft()).toBeNull();
      expect(t.note()).toBeNull();
    });

    it('cerrar con la nota cambiada pregunta; si se responde que no, sigue abierta con lo escrito', async () => {
      const t = await create();
      type(t.note()!, 'A medias');
      confirmSpy.mockReturnValue(false);
      t.q<HTMLButtonElement>('button[aria-label="Cerrar la ficha"]')!.click();
      t.render();
      expect(confirmSpy).toHaveBeenCalledWith(DISCARD_QUESTION);
      expect(t.host.closed).toBe(0);
      expect(t.note()!.value).toBe('A medias');

      // Con la nota escrita igual que la guardada (solo espacios de más), no hay nada que perder.
      confirmSpy.mockClear();
      type(t.note()!, ' Antes ');
      t.q<HTMLButtonElement>('button[aria-label="Cerrar la ficha"]')!.click();
      expect(confirmSpy).not.toHaveBeenCalled();
      expect(t.host.closed).toBe(1);
    });

    it('el primer Escape en la nota la cancela; el segundo cierra la ficha', async () => {
      const t = await create();
      type(t.note()!, 'A medias');
      t.render();
      t.note()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      t.render();
      expect(t.host.closed).toBe(0);
      expect(t.note()!.value).toBe('Antes');
      t.note()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      expect(t.host.closed).toBe(1);
      expect(confirmSpy).not.toHaveBeenCalled();
    });
  });

  // ------------------------------------------------------------------ foco

  describe('el foco no se pierde al guardar lo que se elige', () => {
    it('vuelve al selector de prioridad, a la fecha y, tras «Quitar fecha», a la fecha', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01' })));
      const pending = new Subject<TaskDetailResponse>();
      updateTaskPriority.mockReturnValue(pending);
      const t = await create();
      document.body.appendChild(t.fixture.nativeElement);
      try {
        t.select().focus();
        choose(t.select(), 'HIGH');
        t.render();
        // Desactivado mientras se guarda: el navegador le quita el foco.
        t.select().blur();
        pending.next(detail({ priority: 'HIGH', dueDate: '2027-04-01' }));
        t.render();
        await t.fixture.whenStable();
        expect(document.activeElement).toBe(t.select());

        updateTaskDeadline.mockReturnValue(of(detail({ dueDate: '2027-04-02', deadlineVersion: 4 })));
        t.date().focus();
        choose(t.date(), '2027-04-02');
        t.date().blur();
        t.render();
        await t.fixture.whenStable();
        expect(document.activeElement).toBe(t.date());

        clearTaskDeadline.mockReturnValue(of(detail({ deadlineVersion: 5 })));
        const clear = clearButton(t)!;
        clear.focus();
        clear.click();
        t.render();
        await t.fixture.whenStable();
        expect(clearButton(t)).toBeUndefined();
        expect(document.activeElement).toBe(t.date());
      } finally {
        t.fixture.nativeElement.remove();
      }
    });

    it('también al elegir un color, que vuelve a la muestra elegida', async () => {
      const t = await create();
      const api = TestBed.inject(BoardApiService) as unknown as Record<string, unknown>;
      const pending = new Subject<TaskDetailResponse>();
      api['updateTaskColor'] = vi.fn().mockReturnValue(pending);
      document.body.appendChild(t.fixture.nativeElement);
      try {
        const green = t.q<HTMLButtonElement>('button[aria-label="Verde"]')!;
        green.focus();
        green.click();
        t.render();
        green.blur();
        pending.next(detail({ color: 'GREEN' }));
        t.render();
        await t.fixture.whenStable();
        expect(document.activeElement).toBe(t.q('button[aria-label="Verde"]'));
      } finally {
        t.fixture.nativeElement.remove();
      }
    });

    it('si el foco ya se fue a otro control de la ficha, no se lo quita', async () => {
      const pending = new Subject<TaskDetailResponse>();
      updateTaskPriority.mockReturnValue(pending);
      const t = await create();
      document.body.appendChild(t.fixture.nativeElement);
      try {
        t.select().focus();
        choose(t.select(), 'HIGH');
        t.render();
        const title = t.q<HTMLTextAreaElement>('#task-title')!;
        title.focus();
        pending.next(detail({ priority: 'HIGH' }));
        t.render();
        await t.fixture.whenStable();
        expect(document.activeElement).toBe(title);
      } finally {
        t.fixture.nativeElement.remove();
      }
    });
  });

  // ------------------------------------------------------------------ solo lectura

  describe('solo lectura', () => {
    it('sin «editar tareas»: prioridad, fecha con hora y nota en texto, sin controles', async () => {
      getTask.mockReturnValue(of(detail({ priority: 'HIGH', dueAt: local(2027, 4, 1, 9, 5).toISOString(), dueNote: 'Pendiente' })));
      const t = await create(host => host.canEdit.set(false));
      expect(t.q('#task-priority')).toBeNull();
      expect(t.q('#task-due-date, #task-due-time, #task-due-note')).toBeNull();
      expect(clearButton(t)).toBeUndefined();
      const values = [...t.el.querySelectorAll('.sheet-data-value')].map(v => v.textContent!.replace(/\s+/g, ' ').trim());
      expect(values).toEqual(['Sin color', 'Alta', '1 abr 2027, 09:05', 'Sin responsables']);
      expect(t.q('.sheet-due-note')!.textContent).toBe('Pendiente');

      t.sheet().choosePriority({ target: { value: 'LOW' } } as unknown as Event);
      t.sheet().clearDeadline();
      t.sheet().startNoteDraft();
      expect(updateTaskPriority).not.toHaveBeenCalled();
      expect(clearTaskDeadline).not.toHaveBeenCalled();
      expect(t.sheet().noteDraft()).toBeNull();
    });

    it('sin fecha y sin permiso dice «Sin fecha»; vencida, en rojo con la palabra', async () => {
      const t = await create(host => host.canEdit.set(false));
      expect(t.q('.sheet-deadline .sheet-data-value')!.textContent!.trim()).toBe('Sin fecha');

      getTask.mockReturnValue(of(detail({ dueDate: '2027-03-01' })));
      t.sheet().refresh();
      t.render();
      const value = t.q('.sheet-deadline .sheet-data-value')!;
      expect(value.classList).toContain('overdue');
      expect(value.textContent).toContain('Vencida');
    });

    it('desde el Archivo, todo en solo lectura aunque se tenga permiso', async () => {
      const t = await create(host => { host.archived = true; });
      expect(getArchivedTask).toHaveBeenCalledWith('b', 'K-1');
      expect(t.q('#task-priority')).toBeNull();
      expect(t.q('#task-due-date')).toBeNull();
      expect(t.el.querySelectorAll('.sheet-data-value')[1].textContent!.trim()).toBe('Urgente');
    });

    it('si le quitan el permiso con una nota a medias, se cierra el borrador', async () => {
      getTask.mockReturnValue(of(detail({ dueDate: '2027-04-01' })));
      const t = await create();
      type(t.note()!, 'A medias');
      t.host.canEdit.set(false);
      t.render();
      expect(t.sheet().noteDraft()).toBeNull();
      expect(t.q('#task-due-note')).toBeNull();
    });
  });
});
