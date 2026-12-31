import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { vi } from 'vitest';
import { BoardCell, BoardPageComponent, CREATED_HIDDEN_MESSAGE, NOW_HIDDEN_MESSAGE } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  AssigneeResponse, BoardApiService, BoardResponse, ColumnResponse, MemberResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { memberView, testBoard, testUser } from './test-boards';
import { lastToast, toasts } from '../../core/services/toast-testing';
import { By } from '@angular/platform-browser';
import { TaskSheetComponent } from './task-sheet/task-sheet';

/**
 * Filtros en el tablero (Hito 3 §10; diseño §10.1 y §10.2; plan de pruebas de 3-5; criterio 10): botón con el número de
 * activos y «Quitar filtros»; las que no cumplen desaparecen, también al momento por un cambio de otro; columnas,
 * swimlanes y WIP siguen; la tarea recién creada y oculta avisa; recargar los pierde; arrastrar no mueve las ocultas;
 * Lector y ADMIN filtran; el buscador cuenta aparte las ocultas.
 */

function column(id: string, position: number, activeTaskCount = 0): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: 5, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: activeTaskCount
  };
}

const LANES: SwimlaneResponse[] = [
  { id: 'L1', boardId: 'b', name: 'Equipo', position: 0, version: 0, readOnly: false, taskCount: 3 },
  { id: 'L2', boardId: 'b', name: 'Soporte', position: 1, version: 0, readOnly: false, taskCount: 0 }
];

function person(userId: string, displayName = userId): AssigneeResponse {
  return { userId, displayName, active: true };
}

function member(userId: string, displayName: string, active = true): MemberResponse {
  return {
    userId, username: userId, displayName, active, owner: userId === 'u1', permissions: [], profile: 'COLLABORATOR', version: 0,
    joinedAt: ''
  };
}

function task(id: string, columnId: string, position: number, overrides: Partial<TaskResponse> = {}): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId: 'L1', code: id, title: 'Tarea ' + id, position, archived: false, archivedAt: null,
    archiveOrigin: null, createdAt: '', updatedAt: '', version: position, titleVersion: 0, descriptionVersion: 0, color: null,
    priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: [], ...overrides
  };
}

function dropEvent(dragged: TaskResponse, cell: BoardCell, currentIndex: number) {
  return { item: { data: dragged }, container: { data: cell }, currentIndex } as unknown as
    CdkDragDrop<BoardCell, BoardCell, TaskResponse>;
}

describe('BoardPageComponent: filtros', () => {
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };
  const moveTask = vi.fn();
  const createTask = vi.fn();
  const listMembers = vi.fn();
  let current: BoardResponse;
  let tasks: TaskResponse[];
  let onEvent: (event: unknown) => void;

  beforeEach(() => {
    vi.clearAllMocks();
    current = testBoard();
    // «todo», swimlane «Equipo»: K-1 (urgente, de Ana), K-2 (media), K-3 (urgente, de u1). «doing»: K-4 (urgente).
    tasks = [
      task('K-1', 'todo', 0, { priority: 'URGENT', assignees: [person('ana', 'Ana')] }),
      task('K-2', 'todo', 1),
      task('K-3', 'todo', 2, { priority: 'URGENT', assignees: [person('u1')], color: 'RED' }),
      task('K-4', 'doing', 0, { priority: 'URGENT' })
    ];
    onEvent = () => undefined;
    realtime.connect.mockImplementation((_id: string, handler: (event: unknown) => void) => { onEvent = handler; });
    listMembers.mockReturnValue(of([member('u1', 'Yo'), member('ana', 'Ana'), member('carlos', 'Carlos', false)]));
    moveTask.mockReturnValue(of({ task: tasks[0], operation: { wipWarning: false, locationChanged: false, alternativeColumnId: null } }));
  });

  afterEach(() => document.querySelector('.cdk-overlay-container')?.replaceChildren());

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(current),
      listColumns: () => of([column('todo', 0, 3), column('doing', 1, 1), column('done', 2)]),
      listSwimlanes: () => of(LANES),
      listTasks: () => of(tasks.map(t => ({ ...t }))),
      listMembers, moveTask, createTask,
      getTask: (_b: string, id: string) => of({ ...tasks.find(t => t.id === id)!, description: null }),
      listComments: () => of([])
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal(testUser('u1', true)).asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: realtime }] }
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardPageComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  type Fixture = Awaited<ReturnType<typeof create>>;

  const codes = (fixture: Fixture) =>
    [...fixture.nativeElement.querySelectorAll('.task-card .task-code')].map((c: Element) => c.textContent!.trim());
  const filtersButton = (fixture: Fixture) => fixture.nativeElement.querySelector('.filters-button') as HTMLButtonElement;
  const panel = () => document.querySelector<HTMLElement>('.cdk-overlay-container #board-filters-panel');

  function open(fixture: Fixture): HTMLElement {
    if (!panel()) filtersButton(fixture).click();
    fixture.detectChanges();
    return panel()!;
  }

  /** Texto de una opción como se lee, sin el círculo de las iniciales (que es decorativo). */
  function optionText(label: Element): string {
    const copy = label.cloneNode(true) as Element;
    copy.querySelectorAll('[aria-hidden="true"]').forEach(e => e.remove());
    return copy.textContent!.replace(/\s+/g, ' ').trim();
  }

  /** Marca (o desmarca) la casilla del panel con ese texto, dentro de su grupo. */
  function check(fixture: Fixture, group: string, label: string): void {
    const fieldset = [...open(fixture).querySelectorAll('fieldset')].find(f => f.querySelector('legend')!.textContent!.trim() === group)!;
    const option = [...fieldset.querySelectorAll('label')].find(l => optionText(l).startsWith(label))!;
    option.querySelector('input')!.click();
    fixture.detectChanges();
  }

  it('el botón «Filtros» está en la cabecera, junto al buscador, sin número ni «Quitar filtros» al principio', async () => {
    const fixture = await create();
    const tools: HTMLElement = fixture.nativeElement.querySelector('.board-tools');
    const button = filtersButton(fixture);
    expect(tools.contains(button)).toBe(true);
    expect(button.textContent!.trim()).toBe('Filtros');
    expect(button.getAttribute('aria-expanded')).toBe('false');
    expect(fixture.nativeElement.querySelector('.filters-count')).toBeNull();
    expect(fixture.nativeElement.querySelector('.filters-clear')).toBeNull();
    // Todavía no se leen los miembros: se leen al abrir el panel.
    expect(listMembers).not.toHaveBeenCalled();
  });

  it('el panel tiene los cuatro grupos, con las personas del tablero menos quien mira', async () => {
    const fixture = await create();
    const box = open(fixture);
    expect(filtersButton(fixture).getAttribute('aria-expanded')).toBe('true');
    expect(listMembers).toHaveBeenCalledWith('b');
    const groups = [...box.querySelectorAll('fieldset')].map(f => ({
      legend: f.querySelector('legend')!.textContent!.trim(),
      options: [...f.querySelectorAll('label')].map(optionText)
    }));
    expect(groups).toEqual([
      { legend: 'Persona', options: ['Asignadas a mí', 'Ana', 'Carlos · desactivado', 'Sin responsable'] },
      { legend: 'Prioridad', options: ['Baja', 'Media', 'Alta', 'Urgente'] },
      { legend: 'Fecha límite', options: ['Vencidas', 'Vencen en los próximos 7 días', 'Sin fecha'] },
      { legend: 'Color', options: ['Rojo', 'Naranja', 'Amarillo', 'Verde', 'Turquesa', 'Azul', 'Morado', 'Rosa', 'Sin color'] }
    ]);
    expect(box.querySelectorAll('input[type="checkbox"]')).toHaveLength(4 + 4 + 3 + 9);
  });

  it('dentro de un grupo, «o»; entre grupos, «y»; el botón cuenta los activos', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    expect(codes(fixture)).toEqual(['K-1', 'K-3', 'K-4']);
    check(fixture, 'Prioridad', 'Media');
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-3', 'K-4']);
    check(fixture, 'Persona', 'Ana');
    expect(codes(fixture)).toEqual(['K-1']);
    check(fixture, 'Persona', 'Asignadas a mí');
    expect(codes(fixture)).toEqual(['K-1', 'K-3']);
    expect(fixture.nativeElement.querySelector('.filters-count').textContent.trim()).toBe('4');
    expect(filtersButton(fixture).getAttribute('aria-label')).toBe('Filtros: 4 activos');
    check(fixture, 'Color', 'Rojo');
    expect(codes(fixture)).toEqual(['K-3']);
    // Desmarcar devuelve lo de antes.
    check(fixture, 'Color', 'Rojo');
    expect(codes(fixture)).toEqual(['K-1', 'K-3']);
  });

  it('«Sin responsable» deja las que no tienen ninguno; con una persona, las de las dos', async () => {
    const fixture = await create();
    check(fixture, 'Persona', 'Sin responsable');
    expect(codes(fixture)).toEqual(['K-2', 'K-4']);
    check(fixture, 'Persona', 'Ana');
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-4']);
  });

  it('«Quitar filtros» los quita todos de una vez, desde la cabecera y desde el panel', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    check(fixture, 'Fecha límite', 'Sin fecha');
    expect(codes(fixture)).toEqual(['K-1', 'K-3', 'K-4']);
    const clear = fixture.nativeElement.querySelector('.filters-clear') as HTMLButtonElement;
    expect(clear.textContent!.trim()).toBe('Quitar filtros');
    clear.click();
    fixture.detectChanges();
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-3', 'K-4']);
    expect(fixture.nativeElement.querySelector('.filters-count')).toBeNull();
    expect(fixture.nativeElement.querySelector('.filters-clear')).toBeNull();
    // Pulsar fuera del panel lo cierra; al abrirlo otra vez no queda nada marcado.
    expect([...open(fixture).querySelectorAll<HTMLInputElement>('input')].some(i => i.checked)).toBe(false);
    // El del panel, igual.
    check(fixture, 'Color', 'Sin color');
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-4']);
    const inPanel = [...panel()!.querySelectorAll('button')].find(b => b.textContent!.trim() === 'Quitar filtros')!;
    inPanel.click();
    fixture.detectChanges();
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-3', 'K-4']);
    expect(inPanel.disabled).toBe(true);
  });

  it('columnas, swimlanes y WIP siguen aunque queden vacíos', async () => {
    const fixture = await create();
    check(fixture, 'Color', 'Rojo');
    const el: HTMLElement = fixture.nativeElement;
    expect(codes(fixture)).toEqual(['K-3']);
    expect([...el.querySelectorAll('.column-header h2')].map(h => h.textContent!.trim())).toEqual(['todo', 'doing', 'done']);
    expect([...el.querySelectorAll('.row-title span')].map(s => s.textContent!.trim())).toEqual(['Equipo', 'Soporte']);
    // El contador sigue contando todas las tareas, no las visibles.
    expect([...el.querySelectorAll('.wip')].map(w => w.textContent!.trim())).toEqual(['3 / 5', '1 / 5', '0 / 5']);
    // Todas las celdas siguen ahí para soltar: 3 columnas × 2 swimlanes.
    expect(el.querySelectorAll('.cell')).toHaveLength(6);
  });

  it('una tarea que deja de cumplirlos por un cambio de otro desaparece al momento, sin aviso', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    expect(codes(fixture)).toContain('K-1');
    tasks[0] = { ...tasks[0], priority: 'LOW' };
    onEvent({ type: 'TASK_UPDATED', entityId: 'K-1', payload: { field: 'PRIORITY' } });
    fixture.detectChanges();
    expect(codes(fixture)).toEqual(['K-3', 'K-4']);
    expect(lastToast()).toBeUndefined();
    // Y al revés: si pasa a cumplirlos, aparece.
    tasks[1] = { ...tasks[1], priority: 'URGENT' };
    onEvent({ type: 'TASK_UPDATED', entityId: 'K-2', payload: { field: 'PRIORITY' } });
    fixture.detectChanges();
    expect(codes(fixture)).toEqual(['K-2', 'K-3', 'K-4']);
  });

  it('si la cambia quien mira desde la ficha y deja de cumplirlos, desaparece con un aviso', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    const page = fixture.componentInstance;
    page.openTask(tasks[0]);
    fixture.detectChanges();
    tasks[0] = { ...tasks[0], priority: 'HIGH' };
    // La ficha avisa de que guardó algo, como al elegir la prioridad.
    fixture.debugElement.query(By.directive(TaskSheetComponent)).componentInstance.saved.emit();
    fixture.detectChanges();
    expect(codes(fixture)).toEqual(['K-3', 'K-4']);
    expect(lastToast()).toEqual(expect.objectContaining({ kind: 'warning', message: NOW_HIDDEN_MESSAGE }));
  });

  it('si quien mira guarda en la ficha algo que no la oculta, no hay aviso', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    const page = fixture.componentInstance;
    page.openTask(tasks[0]);
    tasks[0] = { ...tasks[0], title: 'Otro título' };
    page.taskSaved();
    fixture.detectChanges();
    expect(codes(fixture)).toContain('K-1');
    expect(lastToast()).toBeUndefined();
    // Sin filtros tampoco.
    page.clearFilters();
    page.openTask(tasks[1]);
    tasks[1] = { ...tasks[1], priority: 'LOW' };
    page.taskSaved();
    expect(lastToast()).toBeUndefined();
  });

  it('el reloj también cuenta: una tarea pasa sola a «Vencidas»', async () => {
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    try {
      vi.setSystemTime(new Date(2027, 2, 15, 12, 0));
      tasks[1] = { ...tasks[1], dueAt: new Date(2027, 2, 15, 12, 0, 20).toISOString() };
      const fixture = await create();
      check(fixture, 'Fecha límite', 'Vencidas');
      expect(codes(fixture)).toEqual([]);
      vi.advanceTimersByTime(30_000);
      fixture.detectChanges();
      expect(codes(fixture)).toEqual(['K-2']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('una tarea recién creada que no cumple los filtros avisa de que está oculta', async () => {
    const created = task('K-9', 'todo', 3);
    createTask.mockReturnValue(of({ task: created, operation: { wipWarning: false, locationChanged: false, alternativeColumnId: null } }));
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    const page = fixture.componentInstance;
    page.openCreate('todo', 'L1');
    page.form.setValue({ code: 'K-9', title: 'Nueva', swimlaneId: 'L1' });
    tasks.push(created);
    page.submitTask();
    fixture.detectChanges();
    expect(createTask).toHaveBeenCalled();
    expect(lastToast()).toEqual(expect.objectContaining({ kind: 'warning', message: CREATED_HIDDEN_MESSAGE }));
    expect(codes(fixture)).not.toContain('K-9');
  });

  it('una tarea recién creada que sí cumple, o sin filtros, da el aviso de siempre', async () => {
    const created = task('K-9', 'todo', 3, { priority: 'MEDIUM' });
    createTask.mockReturnValue(of({ task: created, operation: { wipWarning: false, locationChanged: false, alternativeColumnId: null } }));
    const fixture = await create();
    const page = fixture.componentInstance;
    page.openCreate('todo', 'L1');
    page.form.setValue({ code: 'K-9', title: 'Nueva', swimlaneId: 'L1' });
    page.submitTask();
    expect(lastToast()).toEqual(expect.objectContaining({ kind: 'success', message: 'Tarea creada.' }));
    check(fixture, 'Prioridad', 'Media');
    page.openCreate('todo', 'L1');
    page.form.setValue({ code: 'K-9', title: 'Nueva', swimlaneId: 'L1' });
    page.submitTask();
    expect(toasts().map(t => t.message)).not.toContain(CREATED_HIDDEN_MESSAGE);
  });

  it('oculta y por encima del WIP: salen los dos avisos', async () => {
    const created = task('K-9', 'todo', 3);
    createTask.mockReturnValue(of({ task: created, operation: { wipWarning: true, locationChanged: false, alternativeColumnId: null } }));
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    const page = fixture.componentInstance;
    page.openCreate('todo', 'L1');
    page.form.setValue({ code: 'K-9', title: 'Nueva', swimlaneId: 'L1' });
    page.submitTask();
    expect(toasts().map(t => t.message)).toEqual([
      'Operación realizada, pero la columna supera su límite WIP.', CREATED_HIDDEN_MESSAGE
    ]);
  });

  it('al recargar la página se pierden: un tablero nuevo empieza sin filtros', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    expect(codes(fixture)).toHaveLength(3);
    fixture.destroy();
    document.querySelector('.cdk-overlay-container')?.replaceChildren();
    const again = TestBed.createComponent(BoardPageComponent);
    again.componentRef.setInput('boardId', 'b');
    again.detectChanges();
    expect(codes(again)).toEqual(['K-1', 'K-2', 'K-3', 'K-4']);
    expect(again.nativeElement.querySelector('.filters-count')).toBeNull();
    // Nada se guarda en el navegador.
    expect(localStorage).toHaveLength(0);
    expect(sessionStorage).toHaveLength(0);
  });

  it('arrastrar con tarjetas ocultas no las mueve: la tarjeta va junto a la visible vecina', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    // Visibles en «todo»: K-1 y K-3 (K-2, oculta, entre medias). Se suelta K-4 delante de K-3 (índice 1).
    fixture.componentInstance.drop(dropEvent(tasks[3], { columnId: 'todo', swimlaneId: 'L1' }, 1));
    expect(moveTask).toHaveBeenCalledWith('b', 'K-4', { expectedVersion: 0, columnId: 'todo', swimlaneId: 'L1', position: 2 });
    // K-2 sigue detrás de K-1 en el grupo completo: delante de K-3 quedan K-1, K-2 y ahora K-4.
  });

  it('las flechas ↑ ↓ saltan las ocultas', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    const page = fixture.componentInstance;
    // K-3 sube por encima de K-1 (salta K-2, oculta): posición 0.
    expect(page.canMove(tasks[2], 'up')).toBe(true);
    page.move(tasks[2], 'up');
    expect(moveTask).toHaveBeenCalledWith('b', 'K-3', { expectedVersion: 2, columnId: 'todo', swimlaneId: 'L1', position: 0 });
    // K-3 no puede bajar: no hay ninguna visible detrás.
    expect(page.canMove(tasks[2], 'down')).toBe(false);
  });

  it('en pantalla, la flecha «Bajar» de la última visible se desactiva aunque haya ocultas detrás', async () => {
    const fixture = await create();
    check(fixture, 'Prioridad', 'Urgente');
    check(fixture, 'Persona', 'Ana');
    // Solo se ve K-1 en «todo»: detrás quedan K-2 y K-3, ocultas.
    const card = [...fixture.nativeElement.querySelectorAll('.task-card')]
      .find((c: Element) => c.querySelector('.task-code')!.textContent!.trim() === 'K-1') as HTMLElement;
    expect((card.querySelector('[aria-label="Bajar"]') as HTMLButtonElement).disabled).toBe(true);
    expect((card.querySelector('[aria-label="Subir"]') as HTMLButtonElement).disabled).toBe(true);
    expect((card.querySelector('[aria-label="Mover a la columna siguiente"]') as HTMLButtonElement).disabled).toBe(false);
  });

  it('Escape cierra el panel y devuelve el foco al botón; pulsar fuera también lo cierra', async () => {
    const fixture = await create();
    const box = open(fixture);
    box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(panel()).toBeNull();
    expect(document.activeElement).toBe(filtersButton(fixture));
    // Pulsar el botón otra vez lo abre y otra más lo cierra.
    filtersButton(fixture).click();
    fixture.detectChanges();
    expect(panel()).not.toBeNull();
    filtersButton(fixture).click();
    fixture.detectChanges();
    expect(panel()).toBeNull();
  });

  it('quien sale del tablero deja de estar marcado y desaparece de la lista', async () => {
    const fixture = await create();
    check(fixture, 'Persona', 'Ana');
    expect(codes(fixture)).toEqual(['K-1']);
    listMembers.mockReturnValue(of([member('u1', 'Yo')]));
    tasks[0] = { ...tasks[0], assignees: [] };
    onEvent({ type: 'MEMBER_REMOVED', entityId: 'ana' });
    fixture.detectChanges();
    expect(listMembers).toHaveBeenCalledTimes(2);
    expect(open(fixture).textContent).not.toContain('Ana');
    expect(fixture.componentInstance.filterCount()).toBe(0);
    expect(codes(fixture)).toEqual(['K-1', 'K-2', 'K-3', 'K-4']);
  });

  describe('buscador con filtros (PO, 31/12/2026)', () => {
    function type(fixture: Fixture, text: string): void {
      const input = fixture.nativeElement.querySelector('#board-search') as HTMLInputElement;
      input.value = text;
      input.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }
    const status = (fixture: Fixture) => fixture.nativeElement.querySelector('#board-search-status').textContent.trim();

    it('marca solo las visibles y cuenta aparte las ocultas', async () => {
      const fixture = await create();
      check(fixture, 'Prioridad', 'Urgente');
      type(fixture, 'k-');
      expect(status(fixture)).toBe('1 de 3 · 1 oculta por los filtros');
      expect(fixture.nativeElement.querySelectorAll('.task-card.search-hit')).toHaveLength(3);
      type(fixture, 'k-2');
      expect(status(fixture)).toBe('Sin resultados · 1 oculta por los filtros');
      // Sin filtros, como siempre.
      fixture.componentInstance.clearFilters();
      fixture.detectChanges();
      expect(status(fixture)).toBe('1 de 1');
    });
  });

  describe('Lector y ADMIN también filtran', () => {
    for (const [name, board] of [
      ['Lector', memberView('READER', [])],
      ['ADMIN', testBoard({ accessType: 'ADMIN', permissions: [], readOnly: true, ownerId: 'owner' })]
    ] as const) {
      it(name, async () => {
        current = board;
        const fixture = await create();
        expect(filtersButton(fixture)).not.toBeNull();
        check(fixture, 'Prioridad', 'Media');
        expect(codes(fixture)).toEqual(['K-2']);
        expect(fixture.nativeElement.querySelector('.filters-clear')).not.toBeNull();
      });
    }
  });
});
