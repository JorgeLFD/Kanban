import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WritableSignal, signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BoardPageComponent } from './board-page';
import { AuthService, User } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { memberView, testBoard, testUser } from './test-boards';

/**
 * Flechas ← ↑ ↓ → de las tarjetas («Mi cuenta», criterios 7, 8 y 10): solo con la opción «Mostrar flechas para mover
 * tareas» encendida y con el permiso de mover. Sin ellas, la tarjeta se sigue pudiendo arrastrar.
 */

function column(id: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 1, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 1
  };
}

const lane: SwimlaneResponse = { id: 'L1', boardId: 'b', name: 'Equipo', position: 0, version: 0, readOnly: false, taskCount: 1 };

function task(id: string, columnId: string): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId: 'L1', code: id, title: id, position: 0, archived: false, archivedAt: null,
    archiveOrigin: null, createdAt: '', updatedAt: '', version: 0, titleVersion: 0,
    descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
  };
}

const ARROW_LABELS = ['Mover a la columna anterior', 'Subir', 'Bajar', 'Mover a la columna siguiente'];

describe('BoardPageComponent: flechas de las tarjetas', () => {
  let user: WritableSignal<User>;
  const moveTask = vi.fn();
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };

  beforeEach(() => {
    vi.clearAllMocks();
    moveTask.mockReturnValue(of(task('K-1', 'doing')));
  });

  async function create(board: BoardResponse, showMoveArrows: boolean) {
    user = signal(testUser('u1', showMoveArrows));
    const api: Partial<BoardApiService> = {
      getBoard: () => of(board),
      listColumns: () => of([column('todo', 0), column('doing', 1)]),
      listSwimlanes: () => of([lane]),
      listTasks: () => of([task('K-1', 'todo')]),
      moveTask
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: user.asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: realtime }] }
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardPageComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  function arrows(el: HTMLElement): string[] {
    return ARROW_LABELS.filter(label => el.querySelector(`.task-card [aria-label="${label}"]`) !== null);
  }

  it('por defecto (opción apagada) no hay flechas, pero la tarjeta se arrastra y se puede archivar', async () => {
    const fixture = await create(testBoard(), false);
    const el: HTMLElement = fixture.nativeElement;
    expect(arrows(el)).toEqual([]);
    const card = el.querySelector('.task-card')!;
    expect(card.classList).toContain('cdk-drag');
    expect(card.classList).not.toContain('cdk-drag-disabled');
    expect(el.querySelector('[aria-label="Archivar K-1"]')).not.toBeNull();
  });

  it('con la opción encendida se ven las cuatro flechas y mueven la tarea', async () => {
    const fixture = await create(testBoard(), true);
    const el: HTMLElement = fixture.nativeElement;
    expect(arrows(el)).toEqual(ARROW_LABELS);

    (el.querySelector('[aria-label="Mover a la columna siguiente"]') as HTMLButtonElement).click();
    expect(moveTask).toHaveBeenCalledWith('b', 'K-1', expect.objectContaining({ columnId: 'doing' }));
  });

  it('al cambiar la opción en «Mi cuenta» las flechas aparecen y desaparecen sin recargar', async () => {
    const fixture = await create(testBoard(), false);
    const el: HTMLElement = fixture.nativeElement;
    user.set(testUser('u1', true));
    fixture.detectChanges();
    expect(arrows(el)).toEqual(ARROW_LABELS);
    user.set(testUser('u1', false));
    fixture.detectChanges();
    expect(arrows(el)).toEqual([]);
  });

  it('con la opción encendida pero sin permiso de mover (Lector, sin TASK_MOVE, archivado) no hay flechas', async () => {
    for (const board of [
      memberView('READER', []),
      memberView('CUSTOM', ['TASK_EDIT', 'TASK_ARCHIVE']),
      testBoard({ archivedAt: '2026-12-01T00:00:00Z' })
    ]) {
      TestBed.resetTestingModule();
      const fixture = await create(board, true);
      expect(arrows(fixture.nativeElement)).toEqual([]);
    }
  });

  it('sin TASK_MOVE pero con TASK_ARCHIVE la tarjeta conserva Archivar', async () => {
    const fixture = await create(memberView('CUSTOM', ['TASK_EDIT', 'TASK_ARCHIVE']), true);
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('[aria-label="Archivar K-1"]')).not.toBeNull();
    expect(el.querySelector('.task-card')!.classList).toContain('cdk-drag-disabled');
  });
});
