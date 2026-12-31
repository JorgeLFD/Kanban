import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { vi } from 'vitest';
import { BoardCell, BoardPageComponent } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { testBoard, testUser } from './test-boards';
import { lastToast } from '../../core/services/toast-testing';

function board(archivedAt: string | null = null): BoardResponse {
  return testBoard({ archivedAt });
}

function column(id: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 0
  };
}

const lane: SwimlaneResponse = { id: 'L1', boardId: 'b', name: 'Equipo', position: 0, version: 0, readOnly: false, taskCount: 1 };

function task(id: string, columnId: string, swimlaneId: string | null, position = 0): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId, code: id, title: id, position, archived: false, archivedAt: null,
    archiveOrigin: null, createdAt: '', updatedAt: '', version: 0, titleVersion: 0,
    descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
  };
}

/** Lo que entrega el CDK al soltar: tarea arrastrada, celda de destino e indice en ella. */
function dropEvent(dragged: TaskResponse, cell: BoardCell, currentIndex: number) {
  return { item: { data: dragged }, container: { data: cell }, currentIndex } as unknown as
    CdkDragDrop<BoardCell, BoardCell, TaskResponse>;
}

describe('BoardPageComponent', () => {
  let current: BoardResponse;
  const reorderColumn = vi.fn();
  const restoreBoard = vi.fn();
  const moveTask = vi.fn();
  const listTasks = vi.fn();
  const updateTask = vi.fn();
  const getTask = vi.fn();
  const listComments = vi.fn();
  const listMembers = vi.fn();
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };

  beforeEach(() => {
    vi.clearAllMocks();
    current = board();
    listTasks.mockReturnValue(of([]));
    listComments.mockReturnValue(of([]));
    listMembers.mockReturnValue(of([]));
  });

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(current),
      listColumns: () => of([column('doing', 1), column('todo', 0)]),
      listSwimlanes: () => of([lane]),
      listTasks,
      reorderColumn, restoreBoard, moveTask, updateTask, getTask, listComments, listMembers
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

  /** Buscador (PO, 31/12/2026): marca en el tablero las que coinciden, sin lista aparte ni consulta al servidor. */
  describe('buscador', () => {
    function type(fixture: Awaited<ReturnType<typeof create>>, text: string): void {
      const input = fixture.nativeElement.querySelector('#board-search') as HTMLInputElement;
      input.value = text;
      input.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    }
    function key(fixture: Awaited<ReturnType<typeof create>>, name: string, shiftKey = false): KeyboardEvent {
      const event = new KeyboardEvent('keydown', { key: name, shiftKey, cancelable: true });
      fixture.nativeElement.querySelector('#board-search').dispatchEvent(event);
      fixture.detectChanges();
      return event;
    }
    const codes = (fixture: Awaited<ReturnType<typeof create>>, selector: string) =>
      [...fixture.nativeElement.querySelectorAll(selector)].map((c: Element) => c.querySelector('.task-code')!.textContent!.trim());
    const status = (fixture: Awaited<ReturnType<typeof create>>) =>
      fixture.nativeElement.querySelector('#board-search-status').textContent.trim();

    beforeEach(() => {
      // Se leen swimlane a swimlane («Equipo» y luego «Sin asignar») y, en cada uno, columna a columna (todo, doing).
      listTasks.mockReturnValue(of([
        { ...task('K-2', 'doing', 'L1'), title: 'Textos' },
        { ...task('K-1', 'todo', 'L1'), title: 'Diseñar la portada' },
        { ...task('X-9', 'todo', 'L1', 1), title: 'Otra cosa' },
        { ...task('K-3', 'todo', null), title: 'Sin carril' }
      ]));
    });

    it('al escribir marca las que coinciden, atenúa el resto y señala la primera', async () => {
      const fixture = await create();
      type(fixture, 'k-');
      expect(fixture.nativeElement.querySelector('.board-grid').classList).toContain('searching');
      expect(codes(fixture, '.task-card.search-hit')).toEqual(['K-1', 'K-2', 'K-3']);
      expect(codes(fixture, '.task-card:not(.search-hit)')).toEqual(['X-9']);
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-1']);
      expect(status(fixture)).toBe('1 de 3');
      // Ya no hay lista de resultados encima del tablero.
      expect(fixture.nativeElement.querySelector('.search-results')).toBeNull();
    });

    it('encuentra sin acentos («disenar» → «Diseñar») y dice «Sin resultados» si no hay ninguna', async () => {
      const fixture = await create();
      type(fixture, 'disenar');
      expect(codes(fixture, '.task-card.search-hit')).toEqual(['K-1']);
      type(fixture, 'nada');
      expect(codes(fixture, '.task-card.search-hit')).toEqual([]);
      expect(status(fixture)).toBe('Sin resultados');
    });

    it('Intro y ↓ van a la siguiente, Mayúsculas+Intro y ↑ a la anterior, y dan la vuelta', async () => {
      const fixture = await create();
      type(fixture, 'k-');
      expect(key(fixture, 'Enter').defaultPrevented).toBe(true);
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-2']);
      key(fixture, 'ArrowDown');
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-3']);
      expect(status(fixture)).toBe('3 de 3');
      key(fixture, 'Enter');
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-1']);
      key(fixture, 'ArrowUp');
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-3']);
      key(fixture, 'Enter', true);
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-2']);
      // Los botones hacen lo mismo.
      (fixture.nativeElement.querySelector('[aria-label="Siguiente resultado"]') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-3']);
      (fixture.nativeElement.querySelector('[aria-label="Anterior resultado"]') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-2']);
    });

    it('al cambiar lo escrito vuelve a señalar la primera', async () => {
      const fixture = await create();
      type(fixture, 'k-');
      key(fixture, 'Enter');
      type(fixture, 'k-2');
      expect(codes(fixture, '.task-card.search-current')).toEqual(['K-2']);
      expect(status(fixture)).toBe('1 de 1');
    });

    it('Escape y la «×» lo borran y el tablero vuelve a verse entero', async () => {
      const fixture = await create();
      type(fixture, 'k-');
      key(fixture, 'Escape');
      expect((fixture.nativeElement.querySelector('#board-search') as HTMLInputElement).value).toBe('');
      expect(fixture.nativeElement.querySelector('.board-grid').classList).not.toContain('searching');
      expect(fixture.nativeElement.querySelectorAll('.task-card.search-hit, .task-card.search-current')).toHaveLength(0);
      expect(status(fixture)).toBe('');
      type(fixture, 'k-');
      (fixture.nativeElement.querySelector('[aria-label="Borrar la búsqueda"]') as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.board-grid').classList).not.toContain('searching');
      // Sin búsqueda no hay flechas ni «×».
      expect(fixture.nativeElement.querySelector('[aria-label="Borrar la búsqueda"]')).toBeNull();
    });

    it('con el buscador vacío (o solo espacios) no marca nada', async () => {
      const fixture = await create();
      type(fixture, '   ');
      expect(fixture.nativeElement.querySelector('.board-grid').classList).not.toContain('searching');
      expect(status(fixture)).toBe('');
    });

    it('sigue al tablero: si llega una tarea nueva que coincide, se marca sin volver a buscar', async () => {
      const fixture = await create();
      type(fixture, 'k-');
      listTasks.mockReturnValue(of([task('K-7', 'todo', 'L1'), task('X-9', 'todo', 'L1', 1)]));
      fixture.componentInstance.reload();
      fixture.detectChanges();
      expect(codes(fixture, '.task-card.search-hit')).toEqual(['K-7']);
      expect(status(fixture)).toBe('1 de 1');
    });

    it('lleva el tablero hasta la señalada', async () => {
      const fixture = await create();
      const scroll = vi.fn();
      (Element.prototype as unknown as { scrollIntoView: unknown }).scrollIntoView = scroll;
      type(fixture, 'k-');
      key(fixture, 'Enter');
      await fixture.whenStable();
      expect(scroll).toHaveBeenCalled();
      expect((scroll.mock.contexts.at(-1) as Element).querySelector('.task-code')!.textContent!.trim()).toBe('K-2');
      delete (Element.prototype as unknown as { scrollIntoView?: unknown }).scrollIntoView;
    });
  });

  it('mueve una columna una posicion y no permite salirse de los extremos', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    const todo = page.sortedColumns()[0];
    page.openColumnSettings(todo);
    expect(page.elementIndex()).toEqual({ index: 0, count: 2 });
    page.moveElement(-1);
    expect(reorderColumn).not.toHaveBeenCalled();
    reorderColumn.mockReturnValue(of(todo));
    page.moveElement(1);
    expect(reorderColumn).toHaveBeenCalledWith('b', todo, 1);
    expect(page.boardElementForm()).toBeNull();
  });

  it('un tablero archivado es de solo lectura y su propietario puede restaurarlo', async () => {
    current = board('2026-11-26T00:00:00Z');
    const fixture = await create();
    const page = fixture.componentInstance;
    const text = fixture.nativeElement.textContent as string;
    expect(page.canEditTasks()).toBe(false);
    expect(page.canRestoreBoard()).toBe(true);
    expect(text).toContain('Archivado: solo lectura');
    expect(fixture.nativeElement.querySelector('button.inserter')).toBeNull();
    expect(fixture.nativeElement.querySelector('#board-search')).not.toBeNull();

    restoreBoard.mockReturnValue(of(board()));
    current = board();
    page.restoreBoard();
    expect(restoreBoard).toHaveBeenCalled();
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Tablero restaurado.' });
    expect(page.canEditTasks()).toBe(true);
  });

  it('cada celda admite soltar y cada tarjeta se puede arrastrar si se puede editar', async () => {
    listTasks.mockReturnValue(of([task('K-1', 'todo', 'L1')]));
    const fixture = await create();
    const element: HTMLElement = fixture.nativeElement;
    // 2 columnas x 1 swimlane: «Sin asignar» no aparece porque esta vacio.
    expect(element.querySelectorAll('.cell.cdk-drop-list').length).toBe(2);
    const card = element.querySelector('.task-card')!;
    expect(card.classList).toContain('cdk-drag');
    expect(card.classList).not.toContain('cdk-drag-disabled');
    // Con la opción «Mostrar flechas» encendida siguen las flechas, la alternativa de teclado.
    expect(card.querySelector('[aria-label="Mover a la columna siguiente"]')).not.toBeNull();
  });

  it('mientras se arrastra aparece «Sin asignar» para poder soltar alli', async () => {
    listTasks.mockReturnValue(of([task('K-1', 'todo', 'L1')]));
    const fixture = await create();
    const page = fixture.componentInstance;
    page.dragStarted();
    expect(page.rows().map(r => r.name)).toEqual(['Equipo', 'Sin asignar']);
    expect(fixture.nativeElement.querySelectorAll('.cell.cdk-drop-list').length).toBe(4);
    page.dragEnded();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('.cell.cdk-drop-list').length).toBe(2);
  });

  it('al soltar envia el movimiento con el indice de destino y deja la tarjeta alli', async () => {
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1, task('K-2', 'doing', null)]));
    const fixture = await create();
    const page = fixture.componentInstance;
    moveTask.mockReturnValue(of({ task: k1, operation: { wipWarning: true } }));
    listTasks.mockReturnValue(of([task('K-2', 'doing', null), { ...task('K-1', 'doing', null, 1), version: 1 }]));
    page.drop(dropEvent(k1, { columnId: 'doing', swimlaneId: null }, 1));
    expect(moveTask).toHaveBeenCalledWith('b', 'K-1', { expectedVersion: 0, columnId: 'doing', swimlaneId: null, position: 1 });
    expect(page.tasksIn('doing', null).map(t => t.id)).toEqual(['K-2', 'K-1']);
    expect(lastToast()).toMatchObject({ kind: 'warning', message: 'Operación realizada, pero la columna supera su límite WIP.' });
  });

  it('soltar en su mismo sitio no envia nada', async () => {
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1]));
    const fixture = await create();
    fixture.componentInstance.drop(dropEvent(k1, { columnId: 'todo', swimlaneId: 'L1' }, 0));
    expect(moveTask).not.toHaveBeenCalled();
  });

  it('si el servidor rechaza el movimiento no reintenta: vuelve a su sitio, avisa y recarga', async () => {
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1]));
    const fixture = await create();
    const page = fixture.componentInstance;
    listTasks.mockClear();
    moveTask.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { code: 'WIP_LIMIT_EXCEEDED', message: 'La columna ha alcanzado su limite WIP.' }
    })));
    page.drop(dropEvent(k1, { columnId: 'doing', swimlaneId: 'L1' }, 0));
    expect(moveTask).toHaveBeenCalledTimes(1);
    expect(page.tasksIn('todo', 'L1').map(t => t.id)).toEqual(['K-1']);
    expect(lastToast()).toMatchObject({ kind: 'error', message: 'La columna ha alcanzado su limite WIP.' });
    expect(listTasks).toHaveBeenCalledTimes(1);
  });

  it('sin permiso de edicion no se puede arrastrar ni soltar', async () => {
    current = board('2026-11-26T00:00:00Z');
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1]));
    const fixture = await create();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector('.task-card')!.classList).toContain('cdk-drag-disabled');
    expect(element.querySelector('.cell')!.classList).toContain('cdk-drop-list-disabled');
    fixture.componentInstance.drop(dropEvent(k1, { columnId: 'doing', swimlaneId: 'L1' }, 0));
    expect(moveTask).not.toHaveBeenCalled();
  });

  it('un aviso de cambio durante el arrastre no repinta el tablero hasta soltar', async () => {
    let onEvent: (event: unknown) => void = () => undefined;
    realtime.connect.mockImplementation((_id: string, handler: (event: unknown) => void) => { onEvent = handler; });
    const fixture = await create();
    const page = fixture.componentInstance;
    listTasks.mockClear();
    page.dragStarted();
    onEvent({ type: 'TASK_UPDATED' });
    expect(listTasks).not.toHaveBeenCalled();
    page.dragEnded();
    await Promise.resolve();
    expect(listTasks).toHaveBeenCalledTimes(1);
  });

  // La ficha de la tarea (choques, tarea que desaparece...) se prueba en task-sheet/task-sheet.spec.ts.
  it('pulsar una tarjeta abre su ficha, que relee su tarea con cada aviso de ella', async () => {
    let onEvent: (event: unknown) => void = () => undefined;
    realtime.connect.mockImplementation((_id: string, handler: (event: unknown) => void) => { onEvent = handler; });
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1, task('K-2', 'todo', 'L1', 1)]));
    getTask.mockReturnValue(of({ ...k1, description: null }));
    const fixture = await create();
    (fixture.nativeElement.querySelector('[aria-label="Editar K-1"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('app-task-sheet .task-sheet')).not.toBeNull();
    expect(getTask).toHaveBeenCalledTimes(1);

    onEvent({ type: 'TASK_UPDATED', entityId: 'K-1', payload: { field: 'COLOR' } });
    expect(getTask).toHaveBeenCalledTimes(2);
    onEvent({ type: 'TASK_UPDATED', entityId: 'K-2', payload: { field: 'COLOR' } });
    expect(getTask).toHaveBeenCalledTimes(2);
    onEvent({ type: 'COMMENT_CREATED', entityId: 'c1', payload: { taskId: 'K-1' } });
    expect(getTask).toHaveBeenCalledTimes(3);
    onEvent({ type: 'MEMBER_PERMISSIONS_CHANGED', entityId: 'u2', payload: {} });
    expect(getTask).toHaveBeenCalledTimes(4);
  });

  it('con la ficha abierta, los avisos de comentarios de esa tarea releen sus comentarios; los de otra, no', async () => {
    let onEvent: (event: unknown) => void = () => undefined;
    realtime.connect.mockImplementation((_id: string, handler: (event: unknown) => void) => { onEvent = handler; });
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1, task('K-2', 'todo', 'L1', 1)]));
    getTask.mockReturnValue(of({ ...k1, description: null }));
    const fixture = await create();
    (fixture.nativeElement.querySelector('[aria-label="Editar K-1"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(listComments).toHaveBeenCalledTimes(1);
    for (const type of ['COMMENT_CREATED', 'COMMENT_UPDATED', 'COMMENT_DELETED']) {
      onEvent({ type, entityId: 'c1', version: null, payload: { taskId: 'K-1' } });
    }
    expect(listComments).toHaveBeenCalledTimes(4);
    onEvent({ type: 'COMMENT_CREATED', entityId: 'c2', payload: { taskId: 'K-2' } });
    onEvent({ type: 'TASK_UPDATED', entityId: 'K-1', payload: { field: 'COLOR' } });
    expect(listComments).toHaveBeenCalledTimes(4);
  });

  it('con la ficha abierta y su lista de responsables abierta, un aviso de miembros relee esa lista', async () => {
    let onEvent: (event: unknown) => void = () => undefined;
    realtime.connect.mockImplementation((_id: string, handler: (event: unknown) => void) => { onEvent = handler; });
    const k1 = task('K-1', 'todo', 'L1');
    listTasks.mockReturnValue(of([k1]));
    getTask.mockReturnValue(of({ ...k1, description: null }));
    const fixture = await create();
    (fixture.nativeElement.querySelector('[aria-label="Editar K-1"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    (fixture.nativeElement.querySelector('.assignee-toggle') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(listMembers).toHaveBeenCalledTimes(1);
    onEvent({ type: 'TASK_UPDATED', entityId: 'K-1', payload: { field: 'ASSIGNEES' } });
    expect(listMembers).toHaveBeenCalledTimes(1);
    for (const type of ['MEMBER_ADDED', 'MEMBER_REMOVED', 'MEMBER_LEFT']) onEvent({ type, entityId: 'u2' });
    expect(listMembers).toHaveBeenCalledTimes(4);
  });

  it('la tarjeta muestra el icono de mensaje con el número de comentarios, solo si hay alguno', async () => {
    listTasks.mockReturnValue(of([
      { ...task('K-1', 'todo', 'L1'), commentCount: 3 },
      { ...task('K-2', 'todo', 'L1', 1), commentCount: 1 },
      task('K-3', 'todo', 'L1', 2)
    ]));
    const fixture = await create();
    const cards = [...fixture.nativeElement.querySelectorAll('.task-card')] as HTMLElement[];
    const counter = (card: HTMLElement) => card.querySelector('.task-body .task-footer .task-footer-end .task-comments');
    expect(counter(cards[0])!.querySelector('svg')).not.toBeNull();
    expect(counter(cards[0])!.querySelector('span[aria-hidden="true"]')!.textContent!.trim()).toBe('3');
    expect(counter(cards[0])!.getAttribute('title')).toBe('3 comentarios');
    expect(counter(cards[1])!.getAttribute('title')).toBe('1 comentario');
    // Sin comentarios (ni nada más que enseñar) la tarjeta no lleva fila inferior.
    expect(cards[2].querySelector('.task-footer')).toBeNull();
    // El botón de la tarjeta se describe con su fila inferior: el lector de pantalla oye «3 comentarios».
    const body = cards[0].querySelector('.task-body')!;
    const footer = fixture.nativeElement.querySelector('#' + body.getAttribute('aria-describedby')) as HTMLElement;
    expect(footer.textContent).toContain('3 comentarios');
    expect(cards[2].querySelector('.task-body')!.hasAttribute('aria-describedby')).toBe(false);
  });

  it('la barrita de cada tarjeta es la de su color, y gris claro sin color', async () => {
    listTasks.mockReturnValue(of([{ ...task('K-1', 'todo', 'L1'), color: 'GREEN' }, task('K-2', 'todo', 'L1', 1)]));
    const fixture = await create();
    const cards = [...fixture.nativeElement.querySelectorAll('.task-card')] as HTMLElement[];
    expect(cards[0].style.getPropertyValue('--color-task')).toBe('var(--task-color-green)');
    expect(cards[1].style.getPropertyValue('--color-task')).toBe('var(--task-color-none)');
    // El fondo no se tiñe: el color solo va en la variable de la barrita.
    expect(cards[0].style.background).toBe('');
    expect(cards[0].style.backgroundColor).toBe('');
  });
});
