import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { TaskArchiveComponent } from './task-archive';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, ColumnResponse, TaskResponse } from '../../core/services/board-api.service';

function column(id: string, archivedAt: string | null): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position: 0, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt,
    version: 0, activeTaskCount: 0, wipExceeded: false, readOnly: false
  };
}

function task(id: string, columnId: string, archiveOrigin: 'INDIVIDUAL' | 'COLUMN'): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId: null, code: id, title: id, position: null, archived: true,
    archivedAt: '2026-11-26T00:00:00Z', archiveOrigin, createdAt: '', updatedAt: '', version: 1
  };
}

describe('TaskArchiveComponent', () => {
  const restoreTask = vi.fn();

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of({
        id: 'b', name: 'Tablero', description: null, ownerId: 'u1', ownerDisplayName: null, createdAt: '',
        updatedAt: '', archivedAt: null, version: 0, readOnly: false
      }),
      listColumns: (_: string, archived = false) => of(archived ? [column('old', '2026-11-25T00:00:00Z')] : [column('todo', null)]),
      listArchivedTasks: () => of([task('A', 'todo', 'INDIVIDUAL'), task('C', 'old', 'COLUMN')]),
      restoreTask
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
    expect(fixture.componentInstance.notice())
      .toBe('Tarea A restaurada. Su columna esta archivada, asi que se ha colocado en «todo». La columna supera su limite WIP.');
  });
});
