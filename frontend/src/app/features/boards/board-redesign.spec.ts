import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BoardPageComponent } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import { BreadcrumbService } from '../../core/services/breadcrumb.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { memberView, testBoard, testUser } from './test-boards';

/** Tablero y ficha de la tarea con el aspecto nuevo (rediseño visual §4.4 y §4.5, R7 y R8). */

function column(id: string, name: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 1, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 1
  };
}

const LANE: SwimlaneResponse = { id: 'L1', boardId: 'b', name: 'Diseño', position: 0, version: 0, readOnly: false, taskCount: 1 };

const K1: TaskResponse = {
  id: 'K-1', boardId: 'b', columnId: 'doing', swimlaneId: 'L1', code: 'K-1', title: 'Revisar los textos', position: 0,
  archived: false, archivedAt: null, archiveOrigin: null, createdAt: '2026-12-21T09:30:00Z', updatedAt: '', version: 4, titleVersion: 0,
    descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
};

describe('BoardPageComponent: rediseño visual', () => {
  const updateTask = vi.fn();
  const getTask = vi.fn();
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };
  let lanes: SwimlaneResponse[];
  let tasks: TaskResponse[];

  beforeEach(() => {
    vi.clearAllMocks();
    lanes = [LANE];
    tasks = [K1];
    updateTask.mockReturnValue(of({ task: { ...K1, version: 5 }, operation: {} }));
    getTask.mockImplementation(() => of({ ...tasks[0], description: null }));
  });

  async function create(board: BoardResponse = testBoard({ name: 'Sprint 48', description: 'Trabajo de diciembre' })) {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(board),
      listColumns: () => of([column('todo', 'Por hacer', 0), column('doing', 'En curso', 1)]),
      listSwimlanes: () => of(lanes),
      listTasks: () => of(tasks),
      updateTask,
      getTask,
      listComments: () => of([])
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal(testUser('u1')).asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: realtime }] }
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardPageComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  function openSheet(fixture: Awaited<ReturnType<typeof create>>): HTMLElement {
    (fixture.nativeElement.querySelector('.task-card .task-body') as HTMLButtonElement).click();
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('.task-sheet') as HTMLElement;
  }

  describe('cabecera', () => {
    it('muestra el nombre y la descripción, y ya no tiene «← Tableros» (lo sustituye la ruta)', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      expect(el.querySelector('.board-header h1')!.textContent!.trim()).toBe('Sprint 48');
      expect(el.querySelector('.board-header .board-description')!.textContent!.trim()).toBe('Trabajo de diciembre');
      expect(el.querySelector('.back-link')).toBeNull();
    });

    it('sin descripción no se pinta el párrafo', async () => {
      const el: HTMLElement = (await create(testBoard({ description: null }))).nativeElement;
      expect(el.querySelector('.board-header .board-description')).toBeNull();
    });

    it('pone «Tableros › nombre» en la barra superior y lo quita al salir del tablero', async () => {
      const fixture = await create();
      const crumbs = TestBed.inject(BreadcrumbService);
      expect(crumbs.crumbs()).toEqual([{ label: 'Sprint 48' }]);
      fixture.destroy();
      expect(crumbs.crumbs()).toEqual([]);
    });
  });

  describe('tarjeta', () => {
    it('Archivar es un icono con su etiqueta y su tooltip «Archivar», sin el tooltip del navegador', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      const button = el.querySelector('.task-card button.task-archive') as HTMLButtonElement;
      expect(button.getAttribute('aria-label')).toBe('Archivar K-1');
      expect(button.hasAttribute('title')).toBe(false);
      expect(button.querySelector('svg')!.getAttribute('aria-hidden')).toBe('true');
      const tooltip = button.querySelector('.tooltip')!;
      expect(tooltip.textContent!.trim()).toBe('Archivar');
      expect(tooltip.getAttribute('aria-hidden')).toBe('true');
      // Ya no es un botón de texto en la fila del pie.
      expect(el.querySelector('.task-actions')).toBeNull();
    });

    it('un Lector no tiene el icono de archivar', async () => {
      const el: HTMLElement = (await create(memberView('READER', []))).nativeElement;
      expect(el.querySelector('.task-archive')).toBeNull();
    });
  });

  describe('columnas', () => {
    it('tienen siempre el mismo ancho fijo, aunque haya pocas', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      const grid = el.querySelector('.board-grid') as HTMLElement;
      expect(grid.style.gridTemplateColumns).toBe('repeat(2, var(--column-width))');
    });

    it('sin swimlanes, el tablero se marca para que cada columna se desplace por su cuenta', async () => {
      lanes = [];
      tasks = [{ ...K1, swimlaneId: null }];
      const el: HTMLElement = (await create()).nativeElement;
      expect(el.querySelector('.board-page')!.classList).toContain('single-row');
    });

    it('las barras de desplazamiento del tablero y de cada columna son superpuestas, no las del navegador', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      expect(el.querySelector('.board-scroll')!.classList).toContain('overlay-scroll');
      const cells = [...el.querySelectorAll('.cell')];
      expect(cells.length).toBeGreaterThan(0);
      for (const cell of cells) expect(cell.classList).toContain('overlay-scroll');
    });

    it('con swimlanes, se desplaza el tablero entero, como hasta ahora', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      expect(el.querySelector('.board-page')!.classList).not.toContain('single-row');
    });
  });

  /** «Añadir tarea» al final de cada columna, solo sin swimlanes (PO, 31/12/2026). El «+» de la cabecera se queda. */
  describe('«Añadir tarea» al final de la columna', () => {
    function addButtons(el: HTMLElement): HTMLButtonElement[] {
      return [...el.querySelectorAll<HTMLButtonElement>('button.add-task')];
    }

    it('sin swimlanes hay uno al final de cada columna, después de sus tarjetas, y abre «Nueva tarea» en ella', async () => {
      lanes = [];
      tasks = [{ ...K1, swimlaneId: null }];
      const fixture = await create();
      const el: HTMLElement = fixture.nativeElement;
      const buttons = addButtons(el);
      expect(buttons.map(b => b.getAttribute('aria-label'))).toEqual(['Añadir tarea en Por hacer', 'Añadir tarea en En curso']);
      expect(buttons[0].textContent!.trim()).toBe('Añadir tarea');
      // Va el último de su columna, detrás de la tarjeta (K-1 está en «En curso»).
      const cell = buttons[1].closest('.cell')!;
      expect(cell.lastElementChild).toBe(buttons[1]);
      expect(cell.querySelector('.task-card')).not.toBeNull();
      // No es una tarjeta que se pueda arrastrar.
      expect(buttons[0].closest('.task-card')).toBeNull();
      // El «+» de la cabecera sigue.
      expect(el.querySelector('[aria-label="Nueva tarea en Por hacer"]')).not.toBeNull();

      buttons[1].click();
      fixture.detectChanges();
      expect(fixture.componentInstance.taskForm()).toEqual({ columnId: 'doing' });
      expect(el.querySelector('.task-sheet .dialog-context')!.textContent).toContain('Columna: En curso');
    });

    it('con swimlanes no aparece: solo el «+» de la cabecera', async () => {
      const el: HTMLElement = (await create()).nativeElement;
      expect(addButtons(el)).toEqual([]);
      expect(el.querySelector('[aria-label="Nueva tarea en Por hacer"]')).not.toBeNull();
    });

    it('sin permiso para crear tareas (Lector) no aparece', async () => {
      lanes = [];
      tasks = [];
      const el: HTMLElement = (await create(memberView('READER', []))).nativeElement;
      expect(addButtons(el)).toEqual([]);
    });
  });

  describe('ficha de la tarea', () => {
    it('bajo el título dice la columna, la fecha de creación y el swimlane', async () => {
      const sheet = openSheet(await create());
      expect(sheet.querySelector('.task-sheet-color')).not.toBeNull();
      expect(sheet.querySelector('.task-sheet-column')!.textContent!.trim()).toBe('Columna: En curso');
      expect(sheet.querySelector('.task-sheet-created')!.textContent!.trim()).toBe('Creada el 21 dic 2026');
      expect(sheet.querySelector('.task-sheet-meta')!.textContent).toContain('Swimlane: Diseño');
    });

    it('si el tablero no tiene swimlanes, no habla de swimlanes', async () => {
      lanes = [];
      tasks = [{ ...K1, swimlaneId: null }];
      const sheet = openSheet(await create());
      expect(sheet.querySelector('.task-sheet-meta')!.textContent).not.toContain('Swimlane');
    });

    it('código y título se editan en el sitio: campos con su etiqueta, sin título visible de la ventana', async () => {
      const sheet = openSheet(await create());
      const code = sheet.querySelector('#task-code') as HTMLInputElement;
      const title = sheet.querySelector('#task-title') as HTMLTextAreaElement;
      expect(code.value).toBe('K-1');
      expect(title.value).toBe('Revisar los textos');
      expect(code.readOnly).toBe(false);
      expect(title.readOnly).toBe(false);
      expect(sheet.querySelector('label[for="task-code"]')!.textContent).toBe('Código');
      expect(sheet.querySelector('label[for="task-title"]')!.textContent).toBe('Título');
      expect(sheet.querySelector('#task-form-title')!.classList).toContain('visually-hidden');
      expect(sheet.getAttribute('aria-labelledby')).toBe('task-form-title');
    });

    it('Intro en el título guarda en lugar de saltar de línea', async () => {
      const fixture = await create();
      const sheet = openSheet(fixture);
      const title = sheet.querySelector('#task-title') as HTMLTextAreaElement;
      title.value = 'Título nuevo';
      title.dispatchEvent(new Event('input'));
      const enter = new KeyboardEvent('keydown', { key: 'Enter', cancelable: true });
      title.dispatchEvent(enter);
      expect(enter.defaultPrevented).toBe(true);
      expect(updateTask).toHaveBeenCalledWith('b', 'K-1', 0, 'K-1', 'Título nuevo');
    });

    it('un salto de línea pegado en el título se guarda como un espacio', async () => {
      const fixture = await create();
      openSheet(fixture);
      const title = fixture.nativeElement.querySelector('#task-title') as HTMLTextAreaElement;
      title.value = 'Primera\r\n  segunda';
      title.dispatchEvent(new Event('input'));
      title.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      expect(updateTask).toHaveBeenCalledWith('b', 'K-1', 0, 'K-1', 'Primera segunda');
    });

    it('Escape y la «×» cierran la ficha', async () => {
      const fixture = await create();
      let sheet = openSheet(fixture);
      sheet.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.task-sheet')).toBeNull();

      sheet = openSheet(fixture);
      const close = sheet.querySelector('button[aria-label="Cerrar la ficha"]') as HTMLButtonElement;
      close.click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.task-sheet')).toBeNull();
    });

    it('para un Lector son solo texto: no se editan e Intro no guarda', async () => {
      const fixture = await create(memberView('READER', []));
      const sheet = openSheet(fixture);
      const title = sheet.querySelector('#task-title') as HTMLTextAreaElement;
      expect((sheet.querySelector('#task-code') as HTMLInputElement).readOnly).toBe(true);
      expect(title.readOnly).toBe(true);
      title.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      expect(updateTask).not.toHaveBeenCalled();
      expect(sheet.querySelector('.task-sheet-column')!.textContent).toContain('En curso');
    });

    it('«Nueva tarea» sigue siendo el formulario corto, con su título visible y sin barrita', async () => {
      const fixture = await create();
      fixture.componentInstance.openCreate('todo');
      fixture.detectChanges();
      const sheet = fixture.nativeElement.querySelector('.task-sheet') as HTMLElement;
      expect(sheet.classList).toContain('task-sheet-new');
      expect(sheet.querySelector('#task-form-title')!.classList).not.toContain('visually-hidden');
      expect(sheet.querySelector('#task-form-title')!.textContent!.trim()).toBe('Nueva tarea');
      expect(sheet.querySelector('.task-sheet-color')).toBeNull();
      expect(sheet.querySelector('.dialog-context')!.textContent).toContain('Columna: Por hacer');
      expect(sheet.querySelector('input#task-title')).not.toBeNull();
    });
  });
});
