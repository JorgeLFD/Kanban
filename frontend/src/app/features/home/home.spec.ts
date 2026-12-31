import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { Observable, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { HomeComponent } from './home';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, BoardResponse } from '../../core/services/board-api.service';
import { memberView, testBoard } from '../boards/test-boards';
import { lastToast } from '../../core/services/toast-testing';

/**
 * Lista de tableros: propios y compartidos, con su tipo de acceso (especificacion 2b §7, criterio 1), y lo que pide la
 * v0.4 §3.2 y trae el rediseño visual §4.3: descripcion, propietario, ultima modificacion, archivados aparte y filtro.
 */
describe('HomeComponent', () => {
  const ACTIVE = [
    testBoard({ id: 'b1', name: 'Mio', description: 'Tareas del equipo web', updatedAt: '2026-12-21T10:00:00Z' }),
    memberView('BASIC', ['TASK_EDIT', 'TASK_MOVE'], { id: 'b2', name: 'Compartido', ownerDisplayName: 'Bea Martín' }),
    memberView('CUSTOM', ['TASK_EDIT'], { id: 'b3', name: 'Diseño suelto', ownerDisplayName: 'Bea Martín' })
  ];
  const ARCHIVED = [memberView('READER', [], { id: 'b4', name: 'Viejo', archivedAt: '2026-11-27T00:00:00Z', ownerDisplayName: 'Ana' })];

  type BoardList = { active: BoardResponse[]; archived: BoardResponse[] };
  async function create(role: 'USER' | 'ADMIN' = 'USER', list: BoardList = { active: ACTIVE, archived: ARCHIVED },
                        response: Observable<BoardList> = of(list)) {
    const api: Partial<BoardApiService> = { listBoards: () => response };
    await TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: 'u1', displayName: 'Yo', role }).asReadonly(), loading: signal(false) } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(HomeComponent);
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    return fixture;
  }

  function names(el: Element | null): string[] {
    return [...(el?.querySelectorAll('.board-card h3') ?? [])].map(h => h.textContent!.trim());
  }

  function section(el: HTMLElement, titleId: string): Element | null {
    return el.querySelector(`section[aria-labelledby="${titleId}"]`);
  }

  it('muestra cada tablero con «Propietario», el nombre del perfil o «A medida»', async () => {
    const fixture = await create();
    const rows = [...fixture.nativeElement.querySelectorAll('.board-card')].map(card =>
      [(card as HTMLElement).querySelector('a')!.textContent!.trim(), (card as HTMLElement).querySelector('.access-tag')!.textContent!.trim()]);
    expect(rows).toEqual([['Mio', 'Propietario'], ['Compartido', 'Básico'], ['Diseño suelto', 'A medida'], ['Viejo', 'Lector']]);
  });

  it('cada tarjeta lleva su descripción, el propietario («Tú» si es suyo) y la fecha de modificación', async () => {
    const el: HTMLElement = (await create()).nativeElement;
    const [mine, shared] = [...el.querySelectorAll('.board-card')] as HTMLElement[];
    expect(mine.querySelector('.board-description')!.textContent!.trim()).toBe('Tareas del equipo web');
    expect(mine.querySelector('.board-owner')!.textContent!.trim()).toBe('Tú');
    expect(mine.querySelector('.board-updated')!.textContent!.trim()).toBe('21 dic 2026');
    expect(mine.querySelector('a')!.getAttribute('href')).toBe('/boards/b1');
    // Sin descripción no se pinta el párrafo vacío.
    expect(shared.querySelector('.board-description')).toBeNull();
    expect(shared.querySelector('.board-owner')!.textContent!.trim()).toBe('Bea Martín');
  });

  it('los archivados van en su propio apartado, aparte de los activos', async () => {
    const el: HTMLElement = (await create()).nativeElement;
    expect(names(section(el, 'active-boards-title'))).toEqual(['Mio', 'Compartido', 'Diseño suelto']);
    expect(names(section(el, 'archived-boards-title'))).toEqual(['Viejo']);
    expect(el.querySelector('#archived-boards-title')!.textContent).toBe('Archivados');
  });

  it('sin archivados no aparece su apartado', async () => {
    const el: HTMLElement = (await create('USER', { active: ACTIVE, archived: [] })).nativeElement;
    expect(section(el, 'archived-boards-title')).toBeNull();
  });

  it('el filtro busca por nombre sin mayúsculas ni acentos en los dos apartados, y avisa si no hay ninguno', async () => {
    const fixture = await create();
    const el: HTMLElement = fixture.nativeElement;
    const input = el.querySelector('#board-filter') as HTMLInputElement;
    input.value = 'DISENO';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(names(el)).toEqual(['Diseño suelto']);
    expect(section(el, 'archived-boards-title')).toBeNull();

    input.value = 'vie';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(names(el)).toEqual(['Viejo']);

    input.value = 'no existe';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(names(el)).toEqual([]);
    expect(el.querySelector('[role="status"]')!.textContent).toContain('Ningún tablero se llama así');

    input.value = '';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(names(el)).toHaveLength(4);
  });

  it('«Crear tablero» abre el campo del nombre y Cancelar lo cierra', async () => {
    const fixture = await create();
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('#new-board-name')).toBeNull();
    const open = [...el.querySelectorAll('button')].find(b => b.textContent!.includes('Crear tablero'))!;
    open.click();
    fixture.detectChanges();
    expect(el.querySelector('#new-board-name')).not.toBeNull();
    expect(open.getAttribute('aria-expanded')).toBe('true');
    await fixture.whenStable();
    expect(document.activeElement).toBe(el.querySelector('#new-board-name'));
    [...el.querySelectorAll('.new-board button')].find(b => b.textContent!.trim() === 'Cancelar')!.dispatchEvent(new Event('click'));
    fixture.detectChanges();
    expect(el.querySelector('#new-board-name')).toBeNull();
  });

  it('el ADMIN de la plataforma no tiene «Crear tablero» (ADR-004)', async () => {
    const el: HTMLElement = (await create('ADMIN')).nativeElement;
    expect([...el.querySelectorAll('button')].some(b => b.textContent!.includes('Crear tablero'))).toBe(false);
  });

  it('sin tableros invita a crear el primero', async () => {
    const el: HTMLElement = (await create('USER', { active: [], archived: [] })).nativeElement;
    expect(el.querySelector('.empty-state')!.textContent).toContain('Crea el primero');
    expect(el.querySelector('#board-filter')).toBeNull();
  });

  it('si no puede leer los tableros lo dice en un aviso de error, sin banda en la página', async () => {
    const fixture = await create('USER', undefined, throwError(() => new HttpErrorResponse({ status: 0 })));
    expect(lastToast()).toMatchObject({ kind: 'error' });
    expect(fixture.nativeElement.querySelector('.alert')).toBeNull();
  });
});
