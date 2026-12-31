import { TestBed } from '@angular/core/testing';
import { Component, signal, viewChild } from '@angular/core';
import { Subject, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { TaskSheetComponent } from './task-sheet';
import {
  AssigneeResponse, BoardApiService, MemberResponse, TaskDetailResponse, TaskResponse
} from '../../../core/services/board-api.service';
import { AuthService } from '../../../core/services/auth.service';
import { DESCRIPTION_EDITOR_LOADER } from './description-editor-loader';
import { testUser } from '../test-boards';

/**
 * Responsables en la ficha (Hito 3 §8 y §3.1; diseño §3.1, §4 y §7.2; plan de pruebas de 3-3; criterios 1, 6 y 9):
 * un botón abre la lista de miembros con una casilla cada uno; cada marca se guarda al momento y sin versión; no se
 * ofrecen los desactivados (salvo el que ya está, para quitarlo); la lista se relee con los avisos de miembros; lo que
 * se está escribiendo no se toca.
 */

const K1: TaskResponse = {
  id: 'K-1', boardId: 'b', columnId: 'todo', swimlaneId: null, code: 'K-1', title: 'Original', position: 0,
  archived: false, archivedAt: null, archiveOrigin: null, createdAt: '2026-12-21T09:30:00Z', updatedAt: '', version: 4,
  titleVersion: 2, descriptionVersion: 5, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null,
  deadlineVersion: 3, commentCount: 0, assignees: []
};

function detail(assignees: AssigneeResponse[] = [], overrides: Partial<TaskDetailResponse> = {}): TaskDetailResponse {
  return { ...K1, description: null, assignees, ...overrides };
}

function person(id: string, displayName: string, active = true): AssigneeResponse {
  return { userId: id, displayName, active };
}

function member(id: string, displayName: string, active = true): MemberResponse {
  return {
    userId: id, username: id, displayName, active, owner: id === 'ana', permissions: [], profile: 'READER', version: 0,
    joinedAt: ''
  };
}

const MEMBERS = [member('ana', 'Ana Pérez'), member('luis', 'Luis'), member('bea', 'Bea'), member('carlos', 'Carlos', false)];

@Component({
  standalone: true,
  imports: [TaskSheetComponent],
  template: `
    @if (open()) {
      <app-task-sheet boardId="b" [task]="task" [canEdit]="canEdit()" [archived]="archived"
                      (closed)="closed = closed + 1; open.set(false)" (saved)="saved = saved + 1"
                      (pageError)="pageErrors = pageErrors + 1" />
    }`
})
class HostComponent {
  readonly open = signal(true);
  readonly canEdit = signal(true);
  archived = false;
  task = K1;
  closed = 0;
  saved = 0;
  pageErrors = 0;
  readonly sheet = viewChild(TaskSheetComponent);
}

describe('TaskSheetComponent: responsables', () => {
  const getTask = vi.fn();
  const getArchivedTask = vi.fn();
  const listMembers = vi.fn();
  const assignTask = vi.fn();
  const unassignTask = vi.fn();
  const updateTask = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    getTask.mockReturnValue(of(detail()));
    getArchivedTask.mockReturnValue(of(detail([person('luis', 'Luis')], { archived: true })));
    listMembers.mockReturnValue(of(MEMBERS));
  });

  async function create(setup: (host: HostComponent) => void = () => undefined) {
    const api: Partial<BoardApiService> = {
      getTask, getArchivedTask, listMembers, assignTask, unassignTask, updateTask, listComments: () => of([])
    };
    await TestBed.configureTestingModule({
      imports: [HostComponent],
      providers: [
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal(testUser('luis')).asReadonly() } },
        { provide: DESCRIPTION_EDITOR_LOADER, useValue: () => Promise.reject(new Error('sin editor')) }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(HostComponent);
    setup(fixture.componentInstance);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const q = <T extends Element = HTMLElement>(selector: string) => el.querySelector(selector) as T | null;
    const render = () => fixture.detectChanges();
    return {
      fixture, host: fixture.componentInstance, sheet: () => fixture.componentInstance.sheet()!, el, q, render,
      toggle: () => q<HTMLButtonElement>('.assignee-toggle'),
      // «AP Ana Pérez»: las iniciales del círculo y el nombre, cada parte por separado.
      chips: () => [...el.querySelectorAll('.assignee-chip')].map(c =>
        [c.querySelector('.assignee-avatar')!, c.querySelector('.assignee-name')!]
          .map(part => part.textContent!.replace(/\s+/g, ' ').trim()).join(' ')),
      options: () => [...el.querySelectorAll('.assignee-option')].map(o => o.textContent!.replace(/\s+/g, ' ').trim()),
      box: (id: string) => q<HTMLInputElement>(`#assignee-${id}`),
      open: () => {
        q<HTMLButtonElement>('.assignee-toggle')!.click();
        render();
      }
    };
  }

  type Sheet = Awaited<ReturnType<typeof create>>;

  function check(t: Sheet, id: string, checked: boolean): void {
    const box = t.box(id)!;
    box.checked = checked;
    box.dispatchEvent(new Event('change'));
    t.render();
  }

  describe('mostrar', () => {
    it('sin responsables lo dice; con ellos, cada uno con sus iniciales y su nombre', async () => {
      const empty = await create();
      expect(empty.q('#task-assignees-label')!.textContent).toBe('Responsables');
      expect(empty.q('.sheet-assignees .sheet-data-value')!.textContent!.trim()).toBe('Sin responsables');
      TestBed.resetTestingModule();

      getTask.mockReturnValue(of(detail([person('ana', 'Ana Pérez'), person('carlos', 'Carlos', false)])));
      const t = await create();
      expect(t.chips()).toEqual(['AP Ana Pérez', 'C Carlos · desactivado']);
      expect(t.el.querySelectorAll('.assignee-chip.inactive')).toHaveLength(1);
      expect(t.q('.sheet-assignees .sheet-data-value')).toBeNull();
    });

    it('la lista está cerrada al abrir la ficha y no pide los miembros hasta abrirla', async () => {
      const t = await create();
      expect(t.toggle()!.getAttribute('aria-expanded')).toBe('false');
      expect(t.toggle()!.getAttribute('aria-label')).toBe('Elegir responsables');
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(listMembers).not.toHaveBeenCalled();
    });

    it('al abrirla ofrece los miembros activos con su casilla, uno mismo con «(tú)», y no los desactivados', async () => {
      getTask.mockReturnValue(of(detail([person('ana', 'Ana Pérez')])));
      const t = await create();
      t.open();
      expect(listMembers).toHaveBeenCalledWith('b');
      expect(t.toggle()!.getAttribute('aria-expanded')).toBe('true');
      expect(t.options()).toEqual(['AP Ana Pérez', 'L Luis (tú)', 'B Bea']);
      expect(t.box('ana')!.checked).toBe(true);
      expect(t.box('luis')!.checked).toBe(false);
      expect(t.box('carlos')).toBeNull();
      // Cada casilla tiene su nombre: la etiqueta la envuelve.
      expect(t.box('bea')!.closest('label')!.textContent).toContain('Bea');
    });

    it('un desactivado que ya es responsable sí sale, marcado, para poder quitarlo', async () => {
      getTask.mockReturnValue(of(detail([person('carlos', 'Carlos', false)])));
      const t = await create();
      t.open();
      expect(t.options()).toContain('C Carlos · desactivado');
      expect(t.box('carlos')!.checked).toBe(true);
      expect(t.box('carlos')!.disabled).toBe(false);
    });

    it('el botón vuelve a cerrar la lista', async () => {
      const t = await create();
      t.open();
      t.toggle()!.click();
      t.render();
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(t.toggle()!.getAttribute('aria-expanded')).toBe('false');
    });
  });

  describe('elegir (se guarda al marcar)', () => {
    it('marcar asigna al momento, sin versión, y la ficha se pone con la respuesta', async () => {
      assignTask.mockReturnValue(of(detail([person('bea', 'Bea')])));
      const t = await create();
      t.open();
      check(t, 'bea', true);
      expect(assignTask).toHaveBeenCalledWith('b', 'K-1', 'bea');
      expect(t.chips()).toEqual(['B Bea']);
      expect(t.box('bea')!.checked).toBe(true);
      expect(t.host.saved).toBe(1);
    });

    it('uno se puede asignar a sí mismo', async () => {
      assignTask.mockReturnValue(of(detail([person('luis', 'Luis')])));
      const t = await create();
      t.open();
      check(t, 'luis', true);
      expect(assignTask).toHaveBeenCalledWith('b', 'K-1', 'luis');
    });

    it('desmarcar quita a esa persona', async () => {
      getTask.mockReturnValue(of(detail([person('ana', 'Ana Pérez'), person('bea', 'Bea')])));
      unassignTask.mockReturnValue(of(detail([person('ana', 'Ana Pérez')])));
      const t = await create();
      t.open();
      check(t, 'bea', false);
      expect(unassignTask).toHaveBeenCalledWith('b', 'K-1', 'bea');
      expect(assignTask).not.toHaveBeenCalled();
      expect(t.chips()).toEqual(['AP Ana Pérez']);
    });

    it('mientras se guarda una, las casillas quedan desactivadas y no sale una segunda petición', async () => {
      const pending = new Subject<TaskDetailResponse>();
      assignTask.mockReturnValue(pending);
      const t = await create();
      t.open();
      check(t, 'bea', true);
      expect([...t.el.querySelectorAll<HTMLInputElement>('.assignee-option input')].every(b => b.disabled)).toBe(true);
      // Un segundo cambio que llegue igualmente (la casilla de Luis, marcada) no sale mientras va el primero.
      const luis = t.box('luis')!;
      luis.checked = true;
      t.sheet().toggleAssignee(MEMBERS[1], { target: luis } as unknown as Event);
      expect(assignTask).toHaveBeenCalledTimes(1);
      expect(luis.checked).toBe(false);
      pending.next(detail([person('bea', 'Bea')]));
      pending.complete();
      t.render();
      expect([...t.el.querySelectorAll<HTMLInputElement>('.assignee-option input')].some(b => b.disabled)).toBe(false);
    });

    it('si falla, la casilla vuelve a lo guardado y el aviso sale dentro de la ficha', async () => {
      assignTask.mockReturnValue(throwError(() => new HttpErrorResponse({
        status: 500, error: { code: 'INTERNAL_ERROR', message: 'Se ha producido un error inesperado.' }
      })));
      const t = await create();
      t.open();
      check(t, 'bea', true);
      expect(t.box('bea')!.checked).toBe(false);
      expect(t.q('.alert-error')!.textContent).toContain('Se ha producido un error inesperado.');
      expect(t.host.saved).toBe(0);
    });

    it('si esa persona ya no es miembro o se desactivó entretanto, avisa y relee la tarea y la lista', async () => {
      assignTask.mockReturnValue(throwError(() => new HttpErrorResponse({
        status: 404, error: { code: 'MEMBER_NOT_FOUND', message: 'El usuario no es miembro de este tablero.' }
      })));
      const t = await create();
      t.open();
      listMembers.mockReturnValue(of(MEMBERS.filter(m => m.userId !== 'bea')));
      getTask.mockClear();
      check(t, 'bea', true);
      expect(t.q('.alert-error')!.textContent).toContain('no es miembro');
      expect(getTask).toHaveBeenCalledTimes(1);
      expect(t.box('bea')).toBeNull();
      expect(t.host.pageErrors).toBe(0);
    });

    it('con 10 responsables no se pueden marcar más, pero sí quitar, y lo dice', async () => {
      const ten = Array.from({ length: 10 }, (_, i) => person('p' + i, 'Persona ' + i));
      getTask.mockReturnValue(of(detail(ten)));
      const t = await create();
      t.open();
      expect(t.box('bea')!.disabled).toBe(true);
      expect(t.q('.assignee-note')!.textContent).toContain('como mucho 10 responsables');
      TestBed.resetTestingModule();

      getTask.mockReturnValue(of(detail(ten.slice(0, 9))));
      const nine = await create();
      nine.open();
      expect(nine.box('bea')!.disabled).toBe(false);
      expect(nine.q('.assignee-note')).toBeNull();
    });

    it('si otro llenó los 10 entretanto, el servidor lo rechaza y la ficha relee', async () => {
      assignTask.mockReturnValue(throwError(() => new HttpErrorResponse({
        status: 409, error: { code: 'TASK_ASSIGNEE_LIMIT', message: 'Una tarea puede tener como mucho 10 responsables.' }
      })));
      const t = await create();
      t.open();
      getTask.mockClear();
      check(t, 'bea', true);
      expect(t.q('.alert-error')!.textContent).toContain('como mucho 10');
      expect(getTask).toHaveBeenCalledTimes(1);
    });

    it('sin permiso (403) es un error de la pantalla, no de la ficha', async () => {
      assignTask.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403, error: { code: 'INSUFFICIENT_PERMISSIONS' } })));
      const t = await create();
      t.open();
      check(t, 'bea', true);
      expect(t.host.pageErrors).toBe(1);
      expect(t.box('bea')!.checked).toBe(false);
    });
  });

  describe('teclado', () => {
    it('Escape con la lista abierta la cierra, devuelve el foco al botón y no cierra la ficha', async () => {
      const t = await create();
      t.open();
      t.box('bea')!.focus();
      t.box('bea')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      t.render();
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(document.activeElement).toBe(t.toggle());
      expect(t.host.closed).toBe(0);
      // Un segundo Escape ya cierra la ficha.
      t.toggle()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      t.render();
      expect(t.host.closed).toBe(1);
    });
  });

  describe('tiempo real', () => {
    it('un aviso de miembros relee la lista abierta; cerrada, no la pide', async () => {
      const t = await create();
      t.sheet().membersChanged();
      expect(listMembers).not.toHaveBeenCalled();
      t.open();
      listMembers.mockReturnValue(of([...MEMBERS, member('dani', 'Dani')]));
      t.sheet().membersChanged();
      t.render();
      expect(listMembers).toHaveBeenCalledTimes(2);
      expect(t.options()).toContain('D Dani');
    });

    it('releer la tarea pone los responsables nuevos y no toca el título que se está escribiendo', async () => {
      const t = await create();
      const title = t.q<HTMLTextAreaElement>('#task-title')!;
      title.value = 'A medias';
      title.dispatchEvent(new Event('input'));
      getTask.mockReturnValue(of(detail([person('bea', 'Bea')], { title: 'De otro', titleVersion: 3 })));
      t.sheet().refresh();
      t.render();
      expect(t.chips()).toEqual(['B Bea']);
      expect(title.value).toBe('A medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });

    it('asignar mientras se escribe el título no cierra ni cambia el borrador', async () => {
      assignTask.mockReturnValue(of(detail([person('bea', 'Bea')])));
      const t = await create();
      const title = t.q<HTMLTextAreaElement>('#task-title')!;
      title.value = 'A medias';
      title.dispatchEvent(new Event('input'));
      t.open();
      check(t, 'bea', true);
      expect(title.value).toBe('A medias');
      expect(t.sheet().titleDraft()).toEqual({ version: 2 });
    });
  });

  describe('solo lectura', () => {
    it('sin «editar tareas»: los responsables se ven, sin botón ni lista', async () => {
      getTask.mockReturnValue(of(detail([person('ana', 'Ana Pérez')])));
      const t = await create(host => host.canEdit.set(false));
      expect(t.chips()).toEqual(['AP Ana Pérez']);
      expect(t.toggle()).toBeNull();
      t.sheet().toggleAssignees();
      t.render();
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(listMembers).not.toHaveBeenCalled();
    });

    it('abierta desde el Archivo: se ven y no se cambian', async () => {
      const t = await create(host => { host.archived = true; });
      expect(t.chips()).toEqual(['L Luis']);
      expect(t.toggle()).toBeNull();
    });

    it('si le quitan el permiso con la lista abierta, la lista se cierra', async () => {
      const t = await create();
      t.open();
      t.host.canEdit.set(false);
      t.render();
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(t.toggle()).toBeNull();
      // Si se lo devuelven, la lista no reaparece abierta sola.
      t.host.canEdit.set(true);
      t.render();
      expect(t.q('#task-assignees-panel')).toBeNull();
      expect(t.toggle()!.getAttribute('aria-expanded')).toBe('false');
    });
  });
});
