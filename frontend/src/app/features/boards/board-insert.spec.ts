import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { BoardPageComponent } from './board-page';
import { AuthService } from '../../core/services/auth.service';
import { BoardRealtimeService } from '../../core/services/board-realtime.service';
import {
  BoardApiService, BoardResponse, ColumnResponse, SwimlaneResponse, TaskResponse
} from '../../core/services/board-api.service';
import { memberView, testBoard } from './test-boards';
import { lastToast } from '../../core/services/toast-testing';

/**
 * Crear columnas y swimlanes en el sitio, desde los «⊕» de los bordes entre cabeceras (como insertar columnas en una
 * tabla). Decisiones del PO del 30/11/2026: tambien para swimlanes, nombre en un cuadro pequeno, sin los campos de la
 * cabecera y, en tactil, «⊕» siempre visible.
 */

function column(id: string, position: number): ColumnResponse {
  return {
    id, boardId: 'b', name: id, position, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount: 0
  };
}

function lane(id: string, position: number): SwimlaneResponse {
  return { id, boardId: 'b', name: id, position, version: 0, readOnly: false, taskCount: 0 };
}

function task(id: string, columnId: string, swimlaneId: string | null): TaskResponse {
  return {
    id, boardId: 'b', columnId, swimlaneId, code: id, title: id, position: 0, archived: false, archivedAt: null,
    archiveOrigin: null, createdAt: '', updatedAt: '', version: 0, titleVersion: 0,
    descriptionVersion: 0, color: null, priority: 'MEDIUM', dueDate: null, dueAt: null, dueNote: null, deadlineVersion: 0, commentCount: 0, assignees: []
  };
}

describe('BoardPageComponent: crear columnas y swimlanes en el sitio', () => {
  let current: BoardResponse;
  let columns: ColumnResponse[];
  let lanes: SwimlaneResponse[];
  let tasks: TaskResponse[];
  const createColumn = vi.fn();
  const createSwimlane = vi.fn();
  const realtime = { status: signal('live'), connect: vi.fn(), disconnect: vi.fn() };

  beforeEach(() => {
    vi.clearAllMocks();
    current = testBoard();
    columns = [column('Doing', 1), column('Todo', 0), column('Done', 2)];
    lanes = [lane('Equipo B', 1), lane('Equipo A', 0)];
    tasks = [];
  });

  afterEach(() => TestBed.resetTestingModule());

  async function create() {
    const api: Partial<BoardApiService> = {
      getBoard: () => of(current),
      listColumns: () => of(columns),
      listSwimlanes: () => of(lanes),
      listTasks: () => of(tasks),
      createColumn, createSwimlane
    };
    await TestBed.configureTestingModule({
      imports: [BoardPageComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: 'u1' }).asReadonly(), sessionExpired: vi.fn() } }
      ]
    }).overrideComponent(BoardPageComponent, {
      set: { providers: [{ provide: BoardRealtimeService, useValue: realtime }] }
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardPageComponent);
    fixture.componentRef.setInput('boardId', 'b');
    fixture.detectChanges();
    return fixture;
  }

  /** Etiquetas de los «⊕» en el orden de la pantalla (el del tabulador). */
  function inserters(root: ParentNode, kind: 'column' | 'lane'): string[] {
    return Array.from(root.querySelectorAll<HTMLButtonElement>(`button.inserter-${kind}`))
      .map(b => b.getAttribute('aria-label')!);
  }

  function button(root: ParentNode, label: string): HTMLButtonElement {
    const found = root.querySelector<HTMLButtonElement>(`[aria-label="${label}"]`);
    if (!found) throw new Error(`No hay boton «${label}»`);
    return found;
  }

  /** El cuadro del nombre flota en la capa del CDK, fuera del componente. */
  function insertBox(): HTMLFormElement | null {
    return document.querySelector<HTMLFormElement>('.cdk-overlay-container .insert-box');
  }

  function typeName(name: string): void {
    const input = insertBox()!.querySelector<HTMLInputElement>('#insert-name')!;
    input.value = name;
    input.dispatchEvent(new Event('input'));
  }

  function clickBoxButton(text: string): void {
    Array.from(insertBox()!.querySelectorAll('button')).find(b => b.textContent!.trim() === text)!.click();
  }

  it('hay un «⊕» en cada borde entre cabeceras, y antes de la primera y despues de la ultima, en orden', async () => {
    const fixture = await create();
    expect(inserters(fixture.nativeElement, 'column')).toEqual([
      'Insertar una columna antes de Todo',
      'Insertar una columna antes de Doing',
      'Insertar una columna antes de Done',
      'Insertar una columna después de Done'
    ]);
    // Son botones de verdad: se alcanzan con el tabulador.
    const first = button(fixture.nativeElement, 'Insertar una columna antes de Todo');
    expect(first.tagName).toBe('BUTTON');
    expect(first.tabIndex).toBe(0);
    expect(first.disabled).toBe(false);
  });

  it('cada «⊕» lleva su linea divisoria discontinua y, con el cuadro abierto, queda marcada', async () => {
    const fixture = await create();
    const element: HTMLElement = fixture.nativeElement;
    const gaps = Array.from(element.querySelectorAll('.column-gap'));
    expect(gaps).toHaveLength(4);
    expect(gaps.every(g => g.querySelector('button.inserter-column') && g.querySelector('.gap-line'))).toBe(true);
    const lanes = Array.from(element.querySelectorAll('.lane-gap'));
    expect(lanes).toHaveLength(3);
    expect(lanes.every(g => g.querySelector('button.inserter-lane') && g.querySelector('.gap-line'))).toBe(true);

    button(element, 'Insertar una columna antes de Doing').click();
    fixture.detectChanges();
    expect(gaps.map(g => g.classList.contains('active'))).toEqual([false, true, false, false]);
    expect(lanes.some(g => g.classList.contains('active'))).toBe(false);
  });

  it('pulsar un «⊕» abre el cuadro del nombre y la columna se crea en ese hueco', async () => {
    const fixture = await create();
    createColumn.mockReturnValue(of(column('Revisión', 1)));
    button(fixture.nativeElement, 'Insertar una columna antes de Doing').click();
    fixture.detectChanges();

    const box = insertBox();
    expect(box).not.toBeNull();
    expect(box!.textContent).toContain('Nombre de la nueva columna');
    expect(box!.textContent).toContain('Crear');
    expect(box!.textContent).toContain('Cancelar');
    typeName('  Revisión ');
    fixture.detectChanges();
    clickBoxButton('Crear');
    fixture.detectChanges();

    expect(createColumn).toHaveBeenCalledWith('b', 'Revisión', 1);
    expect(insertBox()).toBeNull();
  });

  it('los extremos crean la columna al principio (0) y al final (total)', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    createColumn.mockReturnValue(of(column('X', 0)));

    button(fixture.nativeElement, 'Insertar una columna antes de Todo').click();
    page.insertForm.setValue({ name: 'Primera' });
    page.submitInsert();
    expect(createColumn).toHaveBeenLastCalledWith('b', 'Primera', 0);

    fixture.detectChanges();
    button(fixture.nativeElement, 'Insertar una columna después de Done').click();
    page.insertForm.setValue({ name: 'Última' });
    page.submitInsert();
    expect(createColumn).toHaveBeenLastCalledWith('b', 'Última', 3);
  });

  it('Cancelar cierra el cuadro sin crear nada y devuelve el foco al «⊕»; sin nombre no se puede crear', async () => {
    const fixture = await create();
    const plus = button(fixture.nativeElement, 'Insertar una columna antes de Done');
    plus.click();
    fixture.detectChanges();
    const crear = Array.from(insertBox()!.querySelectorAll('button')).find(b => b.textContent!.trim() === 'Crear')!;
    expect(crear.disabled).toBe(true);

    clickBoxButton('Cancelar');
    fixture.detectChanges();
    expect(insertBox()).toBeNull();
    expect(createColumn).not.toHaveBeenCalled();
    expect(document.activeElement).toBe(plus);
  });

  it('Escape cierra el cuadro como Cancelar', async () => {
    const fixture = await create();
    button(fixture.nativeElement, 'Insertar una columna antes de Todo').click();
    fixture.detectChanges();
    insertBox()!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(insertBox()).toBeNull();
    expect(fixture.componentInstance.insert()).toBeNull();
  });

  it('si el servidor rechaza la columna, se cierra el cuadro, se avisa y se recarga', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    createColumn.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { code: 'BOARD_PERMISSION_DENIED', message: 'No tienes permiso.' }
    })));
    button(fixture.nativeElement, 'Insertar una columna antes de Todo').click();
    page.insertForm.setValue({ name: 'Nueva' });
    page.submitInsert();
    fixture.detectChanges();
    expect(page.insert()).toBeNull();
    expect(lastToast()?.message).toContain('Ya no tienes permiso');
  });

  it('ya no estan los campos «Nueva columna» y «Nuevo swimlane» de la cabecera', async () => {
    const fixture = await create();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector('#new-column')).toBeNull();
    expect(element.querySelector('#new-swimlane')).toBeNull();
    expect(element.querySelector('.board-header')!.textContent).not.toContain('Añadir columna');
    expect(element.querySelector('.board-header')!.textContent).not.toContain('Añadir swimlane');
  });

  it('sin columnas hay un «⊕ Añadir la primera columna» siempre visible, que la crea en la posicion 0', async () => {
    columns = [];
    const fixture = await create();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain('Este tablero todavía no tiene columnas.');
    expect(element.textContent).not.toContain('Nueva columna');
    const add = Array.from(element.querySelectorAll('button')).find(b => b.textContent!.includes('Añadir la primera columna'))!;
    expect(add.textContent!.trim()).toBe('Añadir la primera columna');
    expect(add.querySelector('svg.plus-icon')).not.toBeNull();
    expect(add.classList).not.toContain('inserter');

    createColumn.mockReturnValue(of(column('Todo', 0)));
    add.click();
    fixture.detectChanges();
    typeName('Todo');
    fixture.detectChanges();
    clickBoxButton('Crear');
    expect(createColumn).toHaveBeenCalledWith('b', 'Todo', 0);
  });

  describe('swimlanes', () => {
    it('hay un «⊕» antes de cada swimlane y despues del ultimo, en orden', async () => {
      const fixture = await create();
      expect(inserters(fixture.nativeElement, 'lane')).toEqual([
        'Insertar un swimlane antes de Equipo A',
        'Insertar un swimlane antes de Equipo B',
        'Insertar un swimlane después de Equipo B'
      ]);
    });

    it('el swimlane se crea en el hueco pulsado', async () => {
      const fixture = await create();
      createSwimlane.mockReturnValue(of(lane('Nuevo', 1)));
      button(fixture.nativeElement, 'Insertar un swimlane antes de Equipo B').click();
      fixture.detectChanges();
      expect(insertBox()!.textContent).toContain('Nombre del nuevo swimlane');
      typeName('Nuevo');
      fixture.detectChanges();
      clickBoxButton('Crear');
      expect(createSwimlane).toHaveBeenCalledWith('b', 'Nuevo', 1);
      expect(createColumn).not.toHaveBeenCalled();
    });

    it('«Sin asignar» sigue al final y no admite insertar despues: el ultimo «⊕» va antes de el', async () => {
      tasks = [task('K-1', 'Todo', null)];
      const fixture = await create();
      const element: HTMLElement = fixture.nativeElement;
      expect(fixture.componentInstance.rows().map(r => r.name)).toEqual(['Equipo A', 'Equipo B', 'Sin asignar']);
      expect(inserters(element, 'lane')).toEqual([
        'Insertar un swimlane antes de Equipo A',
        'Insertar un swimlane antes de Equipo B',
        'Insertar un swimlane después de Equipo B'
      ]);
      // El ultimo «⊕» esta antes del titulo «Sin asignar», no despues.
      const titles = Array.from(element.querySelectorAll('.row-title, button.inserter-lane'))
        .map(e => e.classList.contains('row-title') ? e.querySelector('span')!.textContent!.trim() : '⊕');
      expect(titles).toEqual(['⊕', 'Equipo A', '⊕', 'Equipo B', '⊕', 'Sin asignar']);

      createSwimlane.mockReturnValue(of(lane('Nuevo', 2)));
      button(element, 'Insertar un swimlane después de Equipo B').click();
      fixture.componentInstance.insertForm.setValue({ name: 'Nuevo' });
      fixture.componentInstance.submitInsert();
      expect(createSwimlane).toHaveBeenCalledWith('b', 'Nuevo', 2);
    });

    it('sin swimlanes hay un «⊕ Añadir swimlane» siempre visible y ningun «⊕» de borde', async () => {
      lanes = [];
      const fixture = await create();
      const element: HTMLElement = fixture.nativeElement;
      expect(inserters(element, 'lane')).toEqual([]);
      const add = Array.from(element.querySelectorAll('button')).find(b => b.textContent!.includes('Añadir swimlane'))!;
      expect(add.textContent!.trim()).toBe('Añadir swimlane');
      expect(add.querySelector('svg.plus-icon')).not.toBeNull();
      createSwimlane.mockReturnValue(of(lane('Equipo', 0)));
      add.click();
      fixture.componentInstance.insertForm.setValue({ name: 'Equipo' });
      fixture.componentInstance.submitInsert();
      expect(createSwimlane).toHaveBeenCalledWith('b', 'Equipo', 0);
    });
  });

  describe('permisos: solo quien gestiona columnas (o swimlanes) ve sus «⊕»', () => {
    function anyInsert(element: HTMLElement): boolean {
      return element.querySelector('button.inserter') !== null
        || element.querySelector('svg.plus-icon') !== null;
    }

    it('un Lector no ve ninguno', async () => {
      current = memberView('READER', []);
      const fixture = await create();
      expect(anyInsert(fixture.nativeElement)).toBe(false);
    });

    it('el ADMIN de la plataforma no ve ninguno', async () => {
      current = testBoard({ accessType: 'ADMIN', permissions: [], readOnly: true, ownerId: 'otro' });
      const fixture = await create();
      expect(anyInsert(fixture.nativeElement)).toBe(false);
    });

    it('en un tablero archivado nadie ve ninguno, tampoco el propietario', async () => {
      current = testBoard({ archivedAt: '2026-11-26T00:00:00Z' });
      const fixture = await create();
      expect(anyInsert(fixture.nativeElement)).toBe(false);
    });

    it('en un tablero archivado y sin columnas no se ofrece «Añadir la primera columna»', async () => {
      current = testBoard({ archivedAt: '2026-11-26T00:00:00Z' });
      columns = [];
      const fixture = await create();
      expect(fixture.nativeElement.textContent).toContain('Este tablero todavía no tiene columnas.');
      expect(anyInsert(fixture.nativeElement)).toBe(false);
    });

    it('con solo gestionar columnas se ven los de columnas y no los de swimlanes', async () => {
      current = memberView('CUSTOM', ['COLUMN_MANAGE']);
      const fixture = await create();
      expect(inserters(fixture.nativeElement, 'column')).toHaveLength(4);
      expect(inserters(fixture.nativeElement, 'lane')).toEqual([]);
    });

    it('con solo gestionar swimlanes se ven los de swimlanes y no los de columnas', async () => {
      current = memberView('CUSTOM', ['SWIMLANE_MANAGE']);
      lanes = [];
      const fixture = await create();
      expect(inserters(fixture.nativeElement, 'column')).toEqual([]);
      expect(Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
        .some(b => b.textContent!.includes('Añadir swimlane'))).toBe(true);
    });
  });
});
