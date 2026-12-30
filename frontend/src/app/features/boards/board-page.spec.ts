import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { CdkDragDrop } from '@angular/cdk/drag-drop';
import { vi } from 'vitest';
import { BoardCell, BoardPageComponent, TASK_CHANGED_MESSAGE } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { testBoard, testUser } from './test-boards';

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
    archiveOrigin: null, createdAt: '', updatedAt: '', version: 0
  };
}

/** Lo que entrega el CDK al soltar: tarea arrastrada, celda de destino e indice en ella. */
function dropEvent(dragged: TaskResponse, cell: BoardCell, currentIndex: number) {
  return { item: { data: dragged }, container: { data: cell }, currentIndex } as unknown as
    CdkDragDrop<BoardCell, BoardCell, TaskResponse>;
}

describe('BoardPageComponent', () => {
  let current: BoardResponse;
  const searchTasks = vi.fn();
  const reorderColumn = vi.fn();
  const restoreBoard = vi.fn();
  const moveTask = vi.fn();
  const listTasks = vi.fn();
  const updateTask = vi.fn();
  const getTask = vi.fn();
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };

  beforeEach(() => {
    vi.clearAllMocks();
    current = board();
    listTasks.mockReturnValue(of([]));
  });

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(current),
      listColumns: () => of([column('doing', 1), column('todo', 0)]),
      listSwimlanes: () => of([lane]),
      listTasks,
      searchTasks, reorderColumn, restoreBoard, moveTask, updateTask, getTask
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

  it('busca por codigo o titulo y muestra la ubicacion de cada resultado', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    searchTasks.mockReturnValue(of([task('K-1', 'todo', 'L1'), task('K-2', 'doing', null)]));
    page.searchForm.setValue({ q: '  k- ' });
    page.search();
    fixture.detectChanges();
    expect(searchTasks).toHaveBeenCalledWith('b', 'k-');
    expect(fixture.nativeElement.querySelector('.search-results').textContent)
      .toContain('2 resultados');
    expect(page.searchResults()!.map(t => page.location(t))).toEqual(['todo · Equipo', 'doing · Sin asignar']);

    page.clearSearch();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.search-results')).toBeNull();
  });

  it('con el buscador vacio no consulta al servidor', async () => {
    const fixture = await create();
    fixture.componentInstance.searchForm.setValue({ q: '   ' });
    fixture.componentInstance.search();
    expect(searchTasks).not.toHaveBeenCalled();
    expect(fixture.componentInstance.searchResults()).toBeNull();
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
    expect(page.notice()).toBe('Tablero restaurado.');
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
    expect(page.notice()).toBe('Operacion realizada, pero la columna supera su limite WIP.');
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
    expect(page.error()).toBeTruthy();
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

  describe('ficha de la tarea (Rev18 §12.4)', () => {
    function conflict(): HttpErrorResponse {
      return new HttpErrorResponse({
        status: 409,
        error: { code: 'RESOURCE_VERSION_CONFLICT', message: 'El recurso ha sido modificado por otro usuario.' }
      });
    }

    function dialogAlert(fixture: { nativeElement: HTMLElement }): string | null {
      return fixture.nativeElement.querySelector('.dialog [role="alert"]')?.textContent?.trim() ?? null;
    }

    it('si otra persona guardo antes, el aviso sale en la ficha, que sigue abierta con el dato vigente', async () => {
      const k1 = task('K-1', 'todo', 'L1');
      listTasks.mockReturnValue(of([k1]));
      const fixture = await create();
      const page = fixture.componentInstance;
      page.openTask(k1);
      page.form.controls.title.setValue('Version de Bea');
      updateTask.mockReturnValue(throwError(() => conflict()));
      getTask.mockReturnValue(of({ ...k1, title: 'Version del PO', version: 1 }));

      page.submitTask();
      fixture.detectChanges();

      expect(updateTask).toHaveBeenCalledTimes(1);
      expect(page.taskForm()).toEqual({ mode: 'edit', task: { ...k1, title: 'Version del PO', version: 1 } });
      expect(page.form.controls.title.value).toBe('Version del PO');
      expect(dialogAlert(fixture)).toBe(TASK_CHANGED_MESSAGE);
      expect(page.error()).toBeNull();

      // Al volver a guardar se envia la version vigente.
      updateTask.mockReturnValue(of({ task: { ...k1, version: 2 }, operation: {} }));
      page.form.controls.title.setValue('Otra vez');
      page.submitTask();
      expect(updateTask).toHaveBeenLastCalledWith('b', expect.objectContaining({ version: 1 }), 'K-1', 'Otra vez');
      expect(page.taskForm()).toBeNull();
      expect(page.taskFormError()).toBeNull();
    });

    it('si la tarea ya no existe, la ficha lo dice y queda solo para consultar', async () => {
      const k1 = task('K-1', 'todo', 'L1');
      listTasks.mockReturnValue(of([k1]));
      const fixture = await create();
      const page = fixture.componentInstance;
      page.openTask(k1);
      updateTask.mockReturnValue(throwError(() => new HttpErrorResponse({
        status: 404, error: { code: 'TASK_NOT_FOUND', message: 'La tarea no existe o no esta disponible.' }
      })));
      page.submitTask();
      fixture.detectChanges();
      expect(page.taskForm()?.mode).toBe('view');
      expect(dialogAlert(fixture)).toContain('ya no existe');
      expect(fixture.nativeElement.querySelector('.dialog button[type="submit"]')).toBeNull();
    });
  });
});
