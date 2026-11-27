import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { HomeComponent } from './home';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService } from '../../core/services/board-api.service';
import { FlashMessageService } from '../../core/services/flash-message.service';
import { memberView, testBoard } from '../boards/test-boards';

/** Lista de tableros: propios y compartidos, con su tipo de acceso (especificacion 2b §7, criterio 1). */
describe('HomeComponent', () => {
  async function create(flash?: string) {
    const api: Partial<BoardApiService> = {
      listBoards: () => of({
        active: [
          testBoard({ id: 'b1', name: 'Mio' }),
          memberView('BASIC', ['TASK_EDIT', 'TASK_MOVE'], { id: 'b2', name: 'Compartido' }),
          memberView('CUSTOM', ['TASK_EDIT'], { id: 'b3', name: 'Suelto' })
        ],
        archived: [memberView('READER', [], { id: 'b4', name: 'Viejo', archivedAt: '2026-11-27T00:00:00Z' })]
      })
    };
    await TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: 'u1', displayName: 'Yo', role: 'USER' }).asReadonly(), loading: signal(false) } }
      ]
    }).compileComponents();
    if (flash) TestBed.inject(FlashMessageService).set(flash);
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('muestra cada tablero con «Propietario», el nombre del perfil o «A medida»', async () => {
    const fixture = await create();
    const rows = [...fixture.nativeElement.querySelectorAll('.board-list li')].map(li =>
      [(li as HTMLElement).querySelector('a')!.textContent!.trim(), (li as HTMLElement).querySelector('.access-tag')!.textContent!.trim()]);
    expect(rows).toEqual([['Mio', 'Propietario'], ['Compartido', 'Básico'], ['Suelto', 'A medida'], ['Viejo', 'Lector']]);
  });

  it('muestra una sola vez el aviso que deja el tablero al volver', async () => {
    const fixture = await create('Ya no eres miembro de este tablero.');
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Ya no eres miembro de este tablero.');
    expect(TestBed.inject(FlashMessageService).take()).toBeNull();
  });
});
