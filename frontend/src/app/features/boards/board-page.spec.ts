import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BoardPageComponent } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';

function board(archivedAt: string | null = null): BoardResponse {
  return {
    id: 'b', name: 'Tablero', description: null, ownerId: 'u1', ownerDisplayName: null, createdAt: '', updatedAt: '',
    archivedAt, version: 3, readOnly: false
  };
}

function column(id: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 0
  };
}

const lane: SwimlaneResponse = { id: 'L1', boardId: 'b', name: 'Equipo', position: 0, version: 0, readOnly: false, taskCount: 1 };

function task(id: string, columnId: string, swimlaneId: string | null): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId, code: id, title: id, position: 0, archived: false, archivedAt: null,
    archiveOrigin: null, createdAt: '', updatedAt: '', version: 0
  };
}

describe('BoardPageComponent', () => {
  let current: BoardResponse;
  const searchTasks = vi.fn();
  const reorderColumn = vi.fn();
  const restoreBoard = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    current = board();
  });

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(current),
      listColumns: () => of([column('doing', 1), column('todo', 0)]),
      listSwimlanes: () => of([lane]),
      listTasks: () => of([]),
      searchTasks, reorderColumn, restoreBoard
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: 'u1' }).asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() } }] }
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
    expect(page.canEdit()).toBe(false);
    expect(page.canRestoreBoard()).toBe(true);
    expect(text).toContain('Archivado: solo lectura');
    expect(fixture.nativeElement.querySelector('#new-column')).toBeNull();
    expect(fixture.nativeElement.querySelector('#board-search')).not.toBeNull();

    restoreBoard.mockReturnValue(of(board()));
    current = board();
    page.restoreBoard();
    expect(restoreBoard).toHaveBeenCalled();
    expect(page.notice()).toBe('Tablero restaurado.');
    expect(page.canEdit()).toBe(true);
  });
});
