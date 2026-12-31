import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { BoardPageComponent, NO_LONGER_MEMBER_MESSAGE } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardEvent, BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { memberView, testUser } from './test-boards';
import { lastToast, toasts } from '../../core/services/toast-testing';

/** Pantalla del tablero segun los permisos de quien mira (diseno 2b §6.2 y §7, criterios 4, 7 y 9). */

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

const READER = memberView('READER', []);
const BASIC = memberView('BASIC', ['TASK_EDIT', 'TASK_MOVE']);

function notFound(): HttpErrorResponse {
  return new HttpErrorResponse({ status: 404, error: { code: 'BOARD_NOT_FOUND', message: 'El tablero no existe.' } });
}

describe('BoardPageComponent segun permisos', () => {
  let current: BoardResponse;
  let getBoard: ReturnType<typeof vi.fn<(id: string) => ReturnType<BoardApiService["getBoard"]>>>;
  const archiveTask = vi.fn();
  const listMembers = vi.fn();
  let onEvent: (event: BoardEvent) => void;
  let onRevoked: () => void;
  const realtime = {
    status: signal('live'),
    connect: vi.fn((_id: string, event: (e: BoardEvent) => void, _sync: () => void, revoked: () => void) => {
      onEvent = event;
      onRevoked = revoked;
    }),
    disconnect: vi.fn()
  };

  beforeEach(() => {
    vi.clearAllMocks();
    current = READER;
    getBoard = vi.fn((_id: string) => of(current));
    listMembers.mockReturnValue(of([]));
  });

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: (id: string) => getBoard(id),
      listColumns: () => of([column('todo', 0), column('doing', 1)]),
      listSwimlanes: () => of([lane]),
      listTasks: () => of([task('K-1', 'todo')]),
      getTask: () => of({ ...task('K-1', 'todo'), description: '<p>Texto <strong>con formato</strong></p>' }),
      listComments: () => of([]),
      archiveTask,
      listMembers,
      listProfiles: () => of([])
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal(testUser('u2', true)).asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: realtime }] }
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardPageComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  function view(fixture: { nativeElement: HTMLElement }) {
    const el = fixture.nativeElement;
    return {
      plus: el.querySelector('[aria-label="Nueva tarea en todo"]'),
      arrows: el.querySelector('[aria-label="Mover a la columna siguiente"]'),
      archive: el.querySelector('[aria-label="Archivar K-1"]'),
      columnMenu: el.querySelector('[aria-label="Ajustes de todo"]'),
      laneMenu: el.querySelector('[aria-label="Ajustes de Equipo"]'),
      boardMenu: el.querySelector('[aria-label="Ajustes del tablero"]'),
      newColumn: el.querySelector('button.inserter-column'),
      newSwimlane: el.querySelector('button.inserter-lane'),
      search: el.querySelector('#board-search'),
      card: el.querySelector('.task-card')!,
      editCard: el.querySelector('[aria-label="Editar K-1"]') as HTMLButtonElement | null,
      viewCard: el.querySelector('[aria-label="Ver K-1"]') as HTMLButtonElement | null
    };
  }

  it('un Lector no ve +, flechas, arrastre ni «⋯», pero si el buscador, el Archivo y los miembros', async () => {
    const fixture = await create();
    const v = view(fixture);
    expect(v.plus).toBeNull();
    expect(v.arrows).toBeNull();
    expect(v.archive).toBeNull();
    expect(v.columnMenu).toBeNull();
    expect(v.laneMenu).toBeNull();
    expect(v.boardMenu).toBeNull();
    expect(v.newColumn).toBeNull();
    expect(v.newSwimlane).toBeNull();
    expect(v.card.classList).toContain('cdk-drag-disabled');
    expect(v.editCard).toBeNull();
    expect(v.viewCard).not.toBeNull();
    expect(v.search).not.toBeNull();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Solo lectura');
    expect(text).toContain('Archivo');
    expect(fixture.nativeElement.querySelector('[aria-label="Miembros del tablero: 2"]')).not.toBeNull();
  });

  it('un Lector abre la tarjeta en una ficha de solo lectura, sin Guardar', async () => {
    const fixture = await create();
    view(fixture).viewCard!.click();
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('.dialog') as HTMLElement;
    expect(dialog).not.toBeNull();
    expect(dialog.querySelector('h2')!.textContent!.trim()).toBe('Tarea');
    expect(dialog.textContent).toContain('Columna: todo');
    expect(dialog.textContent).toContain('Swimlane: Equipo');
    const code = dialog.querySelector('#task-code') as HTMLInputElement;
    const title = dialog.querySelector('#task-title') as HTMLTextAreaElement;
    expect(code.value).toBe('K-1');
    expect(code.readOnly).toBe(true);
    expect(title.readOnly).toBe(true);
    expect(dialog.querySelector('button[type="submit"]')).toBeNull();
    // Se cierra con el aspa; ya no hay botón «Cerrar» abajo (PO, 31/12/2026).
    expect(dialog.querySelector('button[aria-label="Cerrar la ficha"]')).not.toBeNull();
    expect([...dialog.querySelectorAll('button')].some(b => b.textContent!.trim() === 'Cerrar')).toBe(false);
    // Hito 3: la descripción se ve con su formato, sin barra ni botón para editarla, y el color sin selector.
    expect(dialog.querySelector('.description-view strong')!.textContent).toBe('con formato');
    expect(dialog.querySelector('.description-toolbar, .description-edit, .description-add')).toBeNull();
    expect(dialog.querySelector('.color-picker')).toBeNull();
    expect(dialog.querySelector('.sheet-data-value')!.textContent!.trim()).toBe('Sin color');
    // Escribir en el título no abre ningún borrador ni ofrece Guardar.
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(dialog.querySelector('.sheet-part-actions')).toBeNull();
  });

  it('un Básico ve + y flechas y puede arrastrar, pero no Archivar ni los «⋯»', async () => {
    current = BASIC;
    const fixture = await create();
    const v = view(fixture);
    expect(v.plus).not.toBeNull();
    expect(v.arrows).not.toBeNull();
    expect(v.card.classList).not.toContain('cdk-drag-disabled');
    expect(v.editCard).not.toBeNull();
    expect(v.archive).toBeNull();
    expect(v.columnMenu).toBeNull();
    expect(v.laneMenu).toBeNull();
    expect(v.boardMenu).toBeNull();
    expect(v.newColumn).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Solo lectura');
  });

  it('dentro de los «⋯» cada boton aparece solo con su permiso', async () => {
    current = memberView('CUSTOM', ['COLUMN_DELETE', 'SWIMLANE_MANAGE']);
    const fixture = await create();
    const page = fixture.componentInstance;
    expect(view(fixture).columnMenu).toBeNull(); // la columna tiene tareas y falta TASK_DELETE
    expect(view(fixture).laneMenu).not.toBeNull();
    page.openSwimlaneSettings(lane);
    fixture.detectChanges();
    const dialog = fixture.nativeElement.querySelector('.dialog') as HTMLElement;
    expect(dialog.querySelector('#swimlane-name')).not.toBeNull();
    expect(dialog.textContent).not.toContain('Eliminar swimlane');
  });

  it('un aviso MEMBER_PERMISSIONS_CHANGED relee el tablero y cambia los botones sin recargar la pagina', async () => {
    const fixture = await create();
    expect(view(fixture).arrows).toBeNull();
    current = BASIC;
    onEvent({ type: 'MEMBER_PERMISSIONS_CHANGED', boardId: 'b', entityId: 'u2', version: 1, occurredAt: '', actor: 'owner', payload: {} });
    fixture.detectChanges();
    expect(view(fixture).arrows).not.toBeNull();
    expect(view(fixture).plus).not.toBeNull();

    current = READER;
    onEvent({ type: 'MEMBER_PERMISSIONS_CHANGED', boardId: 'b', entityId: 'u2', version: 2, occurredAt: '', actor: 'owner', payload: {} });
    fixture.detectChanges();
    expect(view(fixture).arrows).toBeNull();
  });

  it('un aviso de miembros relee tambien la lista de miembros si esta abierta', async () => {
    const fixture = await create();
    fixture.componentInstance.openMembers();
    fixture.detectChanges();
    expect(listMembers).toHaveBeenCalledTimes(1);
    onEvent({ type: 'MEMBER_ADDED', boardId: 'b', entityId: 'u3', version: 0, occurredAt: '', actor: 'owner', payload: {} });
    expect(listMembers).toHaveBeenCalledTimes(2);
    onEvent({ type: 'TASK_CREATED', boardId: 'b', entityId: 't', version: 0, occurredAt: '', actor: 'owner', payload: {} });
    expect(listMembers).toHaveBeenCalledTimes(2);
  });

  it('el cierre 4403 seguido de 404 avisa «Ya no eres miembro de este tablero» y vuelve a la lista', async () => {
    const fixture = await create();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    getBoard.mockReturnValue(throwError(notFound));
    onRevoked();
    expect(navigate).toHaveBeenCalledWith(['/']);
    expect(lastToast()).toMatchObject({ kind: 'warning', message: NO_LONGER_MEMBER_MESSAGE });
    expect(realtime.disconnect).toHaveBeenCalled();
    // No vuelve a conectar.
    expect(realtime.connect).toHaveBeenCalledTimes(1);
    fixture.destroy();
  });

  it('el cierre 4403 seguido de 200 (le han vuelto a anadir) relee y vuelve a conectar', async () => {
    await create();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate');
    current = BASIC;
    onRevoked();
    expect(navigate).not.toHaveBeenCalled();
    expect(realtime.connect).toHaveBeenCalledTimes(2);
  });

  it('un 403 (le quitaron el permiso con la pantalla abierta) muestra un mensaje claro, no reintenta y relee', async () => {
    current = memberView('CUSTOM', ['TASK_ARCHIVE']);
    const fixture = await create();
    const page = fixture.componentInstance;
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    archiveTask.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { code: 'INSUFFICIENT_PERMISSIONS', message: 'No tienes permisos suficientes.' }
    })));
    getBoard.mockClear();
    current = READER;
    page.archive(task('K-1', 'todo'));
    fixture.detectChanges();
    expect(archiveTask).toHaveBeenCalledTimes(1);
    expect(lastToast()).toMatchObject({ kind: 'error' });
    expect(lastToast()!.message).toContain('Ya no tienes permiso para hacer esto');
    expect(getBoard).toHaveBeenCalledTimes(1);
    expect(view(fixture).archive).toBeNull();
    confirmSpy.mockRestore();
  });

  it('si una escritura responde 404 del tablero (le han retirado), vuelve a la lista', async () => {
    current = memberView('CUSTOM', ['TASK_ARCHIVE']);
    const fixture = await create();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    archiveTask.mockReturnValue(throwError(notFound));
    getBoard.mockReturnValue(throwError(notFound));
    fixture.componentInstance.archive(task('K-1', 'todo'));
    expect(navigate).toHaveBeenCalledWith(['/']);
    // Solo el aviso de que ya no es miembro: el 404 de la escritura no saca otro.
    expect(toasts()).toEqual([expect.objectContaining({ kind: 'warning', message: NO_LONGER_MEMBER_MESSAGE })]);
    confirmSpy.mockRestore();
    fixture.destroy();
  });

  it('salir del tablero vuelve a la lista con su aviso, aunque el servidor corte tambien esta conexion', async () => {
    const leaveBoard = vi.fn();
    const fixture = await create();
    const api = TestBed.inject(BoardApiService) as Partial<BoardApiService>;
    api.leaveBoard = leaveBoard;
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    leaveBoard.mockImplementation(() => {
      onRevoked(); // el 4403 llega antes que la respuesta
      return of(undefined);
    });
    fixture.componentInstance.leaveBoard();
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Has salido del tablero «Tablero».' });
    fixture.destroy();
  });

  it('salir del tablero no saca un error si el aviso de la propia salida llega antes que la respuesta', async () => {
    const leaveBoard = vi.fn();
    const fixture = await create();
    const api = TestBed.inject(BoardApiService) as Partial<BoardApiService>;
    api.leaveBoard = leaveBoard;
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    getBoard.mockReturnValue(throwError(notFound));
    listMembers.mockReturnValue(throwError(notFound));
    leaveBoard.mockImplementation(() => {
      onEvent({ type: 'MEMBER_LEFT', boardId: 'b', entityId: 'u2', version: 0, occurredAt: '', actor: 'u2', payload: {} });
      return of(undefined);
    });
    fixture.componentInstance.leaveBoard();
    expect(toasts()).toEqual([expect.objectContaining({ kind: 'success', message: 'Has salido del tablero «Tablero».' })]);
    fixture.destroy();
  });
});
