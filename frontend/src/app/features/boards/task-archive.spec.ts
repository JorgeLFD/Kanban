import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { TaskArchiveComponent } from './task-archive';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, BoardResponse, ColumnResponse, TaskResponse } from '../../core/services/board-api.service';
import { memberView, testBoard } from './test-boards';
import { lastToast } from '../../core/services/toast-testing';

function column(id: string, archivedAt: string | null): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position: 0, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt,
    version: 0, activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 2
  };
}

function task(id: string, columnId: string, archiveOrigin: 'INDIVIDUAL' | 'COLUMN'): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId: null, code: id, title: id, position: null, archived: true,
    archivedAt: '2026-11-26T00:00:00Z', archiveOrigin, createdAt: '', updatedAt: '', version: 1, titleVersion: 0,
    descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
  };
}

describe('TaskArchiveComponent', () => {
  const restoreTask = vi.fn();
  const restoreColumn = vi.fn();
  const deleteColumn = vi.fn();
  let archivedColumns: ColumnResponse[];
  let currentBoard: BoardResponse;

  beforeEach(() => {
    vi.clearAllMocks();
    currentBoard = testBoard({ version: 0 });
    archivedColumns = [column('old', '2026-11-25T00:00:00Z')];
  });

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(currentBoard),
      listColumns: (_: string, archived = false) => of(archived ? archivedColumns : [column('todo', null)]),
      listArchivedTasks: () => of([task('A', 'todo', 'INDIVIDUAL'), task('C', 'old', 'COLUMN')]),
      restoreTask,
      restoreColumn,
      deleteColumn
    };
    await TestBed.configureTestingModule({
      imports: [TaskArchiveComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: 'u1' }).asReadonly() } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(TaskArchiveComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  it('bloquea la restauracion de una tarea archivada con su columna mientras la columna siga archivada', async () => {
    const fixture = await create();
    const [a, c] = fixture.componentInstance.tasks();
    expect(fixture.componentInstance.blockedByColumn(a)).toBe(false);
    expect(fixture.componentInstance.blockedByColumn(c)).toBe(true);
    expect(fixture.nativeElement.textContent).toContain('restaura antes la columna «old»');
  });

  it('avisa cuando la tarea se restaura en otra columna', async () => {
    const fixture = await create();
    const a = fixture.componentInstance.tasks()[0];
    restoreTask.mockReturnValue(of({ task: a, operation: { wipWarning: true, locationChanged: true, alternativeColumnId: 'todo' } }));
    fixture.componentInstance.restore(a);
    expect(lastToast()).toMatchObject({ kind: 'warning',
      message: 'Tarea A restaurada. Su columna esta archivada, asi que se ha colocado en «todo». La columna supera su limite WIP.' });
  });

  it('lista las columnas archivadas y las restaura avisando del WIP', async () => {
    const fixture = await create();
    expect(fixture.nativeElement.textContent).toContain('Columnas archivadas');
    expect(fixture.nativeElement.textContent).toContain('2 tareas archivadas');
    const old = fixture.componentInstance.archivedColumns()[0];
    restoreColumn.mockReturnValue(of({ ...old, archivedAt: null, warning: 'WIP_LIMIT_EXCEEDED' }));
    fixture.componentInstance.restoreColumn(old);
    expect(restoreColumn).toHaveBeenCalledWith('b', old);
    expect(lastToast()).toMatchObject({ kind: 'warning',
      message: 'Columna old restaurada al principio del tablero. La columna supera su limite WIP.' });
  });

  it('si al restaurar una columna hay codigos ocupados, dice cuales', async () => {
    const fixture = await create();
    restoreColumn.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { code: 'TASK_CODE_ALREADY_EXISTS', message: 'x', conflictingCodes: ['dup-1', 'dup-2'] }
    })));
    fixture.componentInstance.restoreColumn(fixture.componentInstance.archivedColumns()[0]);
    expect(lastToast()).toMatchObject({ kind: 'error',
      message: 'No se puede restaurar: ya hay tareas activas con los codigos dup-1, dup-2. Cambia su codigo o archivalas antes.' });
  });

  it('elimina una columna archivada solo tras confirmar, enviando su recuento', async () => {
    const fixture = await create();
    const old = fixture.componentInstance.archivedColumns()[0];
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false);
    fixture.componentInstance.removeColumn(old);
    expect(deleteColumn).not.toHaveBeenCalled();
    confirmSpy.mockReturnValue(true);
    deleteColumn.mockReturnValue(of(undefined));
    fixture.componentInstance.removeColumn(old);
    expect(confirmSpy).toHaveBeenLastCalledWith(
      '¿Eliminar la columna old? Se eliminaran definitivamente sus 2 tareas, activas y archivadas. No se podra deshacer.');
    expect(deleteColumn).toHaveBeenCalledWith('b', old);
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Columna old eliminada.' });
    confirmSpy.mockRestore();
  });

  it('sin columnas archivadas no muestra la seccion', async () => {
    archivedColumns = [];
    const fixture = await create();
    expect(fixture.nativeElement.textContent).not.toContain('Columnas archivadas');
  });
});

describe('TaskArchiveComponent segun permisos (diseno 2b §6.2)', () => {
  async function create(board: BoardResponse) {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(board),
      listColumns: (_: string, archived = false) => of(archived ? [column('old', '2026-11-25T00:00:00Z')] : [column('todo', null)]),
      listArchivedTasks: () => of([task('A', 'todo', 'INDIVIDUAL')])
    };
    await TestBed.configureTestingModule({
      imports: [TaskArchiveComponent],
      providers: [provideRouter([]), { provide: BoardApiService, useValue: api }]
    }).compileComponents();
    const fixture = TestBed.createComponent(TaskArchiveComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  function buttons(fixture: { nativeElement: HTMLElement }): string[] {
    return [...fixture.nativeElement.querySelectorAll('button:not(.task-open)')].map(b => b.textContent!.trim())
      .filter(t => t !== 'Buscar');
  }

  it('un Lector consulta el Archivo sin botones', async () => {
    const fixture = await create(memberView('READER', []));
    expect(fixture.nativeElement.textContent).toContain('Columnas archivadas');
    expect(buttons(fixture)).toEqual([]);
  });

  it('restaurar tareas con TASK_ARCHIVE; eliminarlas con TASK_DELETE; columnas con sus dos permisos', async () => {
    const fixture = await create(memberView('CUSTOM', ['TASK_ARCHIVE']));
    expect(buttons(fixture)).toEqual(['Restaurar']);
    TestBed.resetTestingModule();
    const other = await create(memberView('CUSTOM', ['COLUMN_MANAGE', 'TASK_ARCHIVE', 'COLUMN_DELETE', 'TASK_DELETE']));
    expect(buttons(other)).toEqual(['Restaurar', 'Eliminar', 'Restaurar', 'Eliminar']);
  });

  it('un 403 explica que le cambiaron los permisos y relee el tablero', async () => {
    let board = memberView('CUSTOM', ['TASK_ARCHIVE']);
    const restore = vi.fn(() => throwError(() => new HttpErrorResponse({ status: 403, error: { code: 'INSUFFICIENT_PERMISSIONS', message: 'x' } })));
    const api: Partial<BoardApiService> = {
      getBoard: () => of(board),
      listColumns: () => of([column('todo', null)]),
      listArchivedTasks: () => of([task('A', 'todo', 'INDIVIDUAL')]),
      restoreTask: restore
    };
    await TestBed.configureTestingModule({
      imports: [TaskArchiveComponent],
      providers: [provideRouter([]), { provide: BoardApiService, useValue: api }]
    }).compileComponents();
    const fixture = TestBed.createComponent(TaskArchiveComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    board = memberView('READER', []);
    fixture.componentInstance.restore(fixture.componentInstance.tasks()[0]);
    fixture.detectChanges();
    expect(restore).toHaveBeenCalledTimes(1);
    expect(lastToast()?.message).toContain('Ya no tienes permiso');
    expect(buttons(fixture)).toEqual([]);
  });
});
