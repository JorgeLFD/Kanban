import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { BoardPageComponent } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import { BoardApiService, ColumnResponse, TaskResponse } from '../../core/services/board-api.service';
import { NOW_TICK_MS } from '../../shared/now';
import { testBoard, testUser } from './test-boards';

/**
 * Fila inferior de la tarjeta (Hito 3 §6, §7 y §13; plan de pruebas de 3-2; criterios 4 y 5): solo alta y urgente,
 * cada una con su palabra; la fecha resumida de este año y de otro; «Vencida» en rojo, que aparece sola.
 */

const COLUMN: ColumnResponse = {
  id: 'todo', boardId: 'b', name: 'Por hacer', position: 0, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null,
  version: 0, activeTaskCount: 1, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 1
};

function task(id: string, overrides: Partial<TaskResponse> = {}): TaskResponse {
  return {
    id, boardId: 'b', columnId: 'todo', swimlaneId: null, code: id, title: 'Tarea ' + id, position: 0,
    archived: false, archivedAt: null, archiveOrigin: null, createdAt: '2026-12-21T09:30:00Z', updatedAt: '', version: 0,
    titleVersion: 0, descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null,
    deadlineVersion: 0, commentCount: 0, ...overrides
  };
}

/** Un momento en la hora del ordenador. */
function local(y: number, m: number, d: number, h = 0, min = 0): Date {
  return new Date(y, m - 1, d, h, min);
}

describe('BoardPageComponent: fila inferior de la tarjeta', () => {
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };
  let tasks: TaskResponse[];

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(local(2027, 3, 15, 12));
    tasks = [];
  });

  afterEach(() => vi.useRealTimers());

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(testBoard()),
      listColumns: () => of([COLUMN]),
      listSwimlanes: () => of([]),
      listTasks: () => of(tasks)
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

  function card(fixture: Awaited<ReturnType<typeof create>>, id: string): HTMLElement {
    const button = fixture.nativeElement.querySelector(`[aria-label="Editar ${id}"]`) as HTMLElement;
    return button.closest('.task-card') as HTMLElement;
  }

  function footer(fixture: Awaited<ReturnType<typeof create>>, id: string): HTMLElement | null {
    return card(fixture, id).querySelector('.task-footer');
  }

  it('las tareas en media o baja y sin fecha no tienen fila inferior', async () => {
    tasks = [task('M-1'), task('B-1', { priority: 'LOW' })];
    const fixture = await create();
    expect(footer(fixture, 'M-1')).toBeNull();
    expect(footer(fixture, 'B-1')).toBeNull();
    expect(card(fixture, 'M-1').querySelector('.task-body')!.hasAttribute('aria-describedby')).toBe(false);
  });

  it('alta y urgente se ven con su palabra y su icono; urgente como insignia', async () => {
    tasks = [task('A-1', { priority: 'HIGH' }), task('U-1', { priority: 'URGENT', position: 1 })];
    const fixture = await create();

    const high = footer(fixture, 'A-1')!.querySelector('.task-priority')!;
    expect(high.textContent!.trim()).toBe('Alta');
    expect(high.classList).toContain('high');
    expect(high.querySelector('svg')).not.toBeNull();

    const urgent = footer(fixture, 'U-1')!.querySelector('.task-priority')!;
    expect(urgent.textContent!.trim()).toBe('Urgente');
    expect(urgent.classList).toContain('urgent');
    expect(urgent.classList).not.toContain('high');
    expect(urgent.querySelector('svg')).not.toBeNull();
    // Sin fecha, la fila solo lleva la prioridad.
    expect(footer(fixture, 'U-1')!.querySelector('.task-due')).toBeNull();
  });

  it('la fecha resumida: de este año sin el año, de otro con el año', async () => {
    tasks = [task('F-1', { dueDate: '2027-12-12' }), task('F-2', { dueDate: '2028-01-05', position: 1 })];
    const fixture = await create();
    const due1 = footer(fixture, 'F-1')!.querySelector('.task-due')!;
    expect(due1.textContent!.replace(/\s+/g, ' ').trim()).toBe('Fecha límite: 12 dic');
    expect(due1.querySelector('.visually-hidden')!.textContent).toBe('Fecha límite: ');
    expect(due1.querySelector('svg')).not.toBeNull();
    expect(footer(fixture, 'F-2')!.querySelector('.task-due')!.textContent).toContain('5 ene 2028');
    // Media y con fecha: sin prioridad en la fila.
    expect(footer(fixture, 'F-1')!.querySelector('.task-priority')).toBeNull();
  });

  it('con hora, solo el día (la hora va en la ficha)', async () => {
    tasks = [task('H-1', { dueAt: local(2027, 3, 20, 9, 30).toISOString() })];
    const fixture = await create();
    const text = footer(fixture, 'H-1')!.textContent!;
    expect(text).toContain('20 mar');
    expect(text).not.toContain('09:30');
  });

  it('la fila describe el botón de la tarjeta para los lectores de pantalla', async () => {
    tasks = [task('D-1', { priority: 'URGENT', dueDate: '2027-04-01' })];
    const fixture = await create();
    const body = card(fixture, 'D-1').querySelector('.task-body')!;
    const row = footer(fixture, 'D-1')!;
    expect(row.parentElement).toBe(body);
    expect(body.getAttribute('aria-describedby')).toBe(row.id);
    expect(row.id).toBe('task-footer-D-1');
  });

  it('una fecha pasada se marca «Vencida» en rojo, con y sin hora', async () => {
    tasks = [
      task('V-1', { dueDate: '2027-03-14' }),
      task('V-2', { dueAt: local(2027, 3, 15, 11, 59).toISOString(), position: 1 }),
      task('V-3', { dueDate: '2027-03-15', position: 2 }),
      task('V-4', { dueAt: local(2027, 3, 15, 12, 1).toISOString(), position: 3 })
    ];
    const fixture = await create();
    for (const id of ['V-1', 'V-2']) {
      const due = footer(fixture, id)!.querySelector('.task-due')!;
      expect(due.classList, id).toContain('overdue');
      expect(due.querySelector('.task-due-flag')!.textContent).toBe('Vencida');
    }
    // Hoy sin hora vence al terminar el día; con hora, dentro de un minuto: aún no.
    for (const id of ['V-3', 'V-4']) {
      const due = footer(fixture, id)!.querySelector('.task-due')!;
      expect(due.classList, id).not.toContain('overdue');
      expect(due.querySelector('.task-due-flag'), id).toBeNull();
    }
  });

  it('«Vencida» aparece sola al pasar el momento, sin recargar', async () => {
    tasks = [task('S-1', { dueAt: local(2027, 3, 15, 12, 0).toISOString() })];
    vi.setSystemTime(local(2027, 3, 15, 11, 59));
    const fixture = await create();
    const due = () => footer(fixture, 'S-1')!.querySelector('.task-due')!;
    expect(due().classList).not.toContain('overdue');

    vi.advanceTimersByTime(NOW_TICK_MS);
    fixture.detectChanges();
    expect(due().classList).not.toContain('overdue');

    vi.advanceTimersByTime(NOW_TICK_MS);
    fixture.detectChanges();
    expect(due().classList).toContain('overdue');
    expect(due().textContent).toContain('Vencida');
  });
});
