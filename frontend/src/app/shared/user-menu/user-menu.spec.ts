import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Component, WritableSignal, signal } from '@angular/core';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { UserMenuComponent } from './user-menu';
import { AuthService, User } from '../../core/services/auth.service';
import { testUser } from '../../features/boards/test-boards';
import { App } from '../../app';

@Component({ template: '' })
class EmptyPage { }

/** Menú con el nombre del usuario, arriba a la derecha en todas las pantallas con sesión («Mi cuenta», P3, criterio 1). */
describe('UserMenuComponent', () => {
  let user: WritableSignal<User | null>;
  const logout = vi.fn();

  async function create(current: User | null) {
    user = signal(current);
    logout.mockReturnValue(of(undefined));
    await TestBed.configureTestingModule({
      imports: [UserMenuComponent],
      providers: [
        provideRouter([{ path: 'account', component: EmptyPage }, { path: 'admin/users', component: EmptyPage }]),
        { provide: AuthService, useValue: { user: user.asReadonly(), loading: signal(false), logout,
          isAuthenticated: () => user() !== null } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(UserMenuComponent);
    fixture.detectChanges();
    return fixture;
  }

  function open(fixture: { nativeElement: HTMLElement; detectChanges(): void }): HTMLElement[] {
    (fixture.nativeElement.querySelector('.user-menu-button') as HTMLButtonElement).click();
    fixture.detectChanges();
    return [...document.querySelectorAll<HTMLElement>('.cdk-overlay-container .user-menu-item')];
  }

  afterEach(() => document.querySelector('.cdk-overlay-container')?.replaceChildren());

  it('un usuario ve su nombre y, al abrirlo, «Mi cuenta» y «Cerrar sesión», sin «Administrar usuarios»', async () => {
    const fixture = await create(testUser('ana', false, { displayName: 'Ana Pérez' }));
    const button = fixture.nativeElement.querySelector('.user-menu-button') as HTMLButtonElement;
    expect(button.textContent).toContain('Ana Pérez');
    expect(button.getAttribute('aria-haspopup')).toBe('menu');
    expect(open(fixture).map(item => item.textContent!.trim())).toEqual(['Mi cuenta', 'Cerrar sesión']);
    expect(button.getAttribute('aria-expanded')).toBe('true');
  });

  it('el ADMIN también tiene «Mi cuenta», además de «Administrar usuarios»', async () => {
    const fixture = await create(testUser('admin', false, { role: 'ADMIN', displayName: 'Admin' }));
    expect(open(fixture).map(item => item.textContent!.trim()))
      .toEqual(['Mi cuenta', 'Administrar usuarios', 'Cerrar sesión']);
  });

  it('«Mi cuenta» lleva a /account', async () => {
    const fixture = await create(testUser('ana'));
    const items = open(fixture);
    items[0].click();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/account');
  });

  it('«Cerrar sesión» cierra la sesión', async () => {
    const fixture = await create(testUser('ana'));
    open(fixture).at(-1)!.click();
    expect(logout).toHaveBeenCalledTimes(1);
  });

  it('el nombre cambia al momento cuando cambia el usuario de la sesión', async () => {
    const fixture = await create(testUser('ana', false, { displayName: 'Ana' }));
    user.set(testUser('ana', false, { displayName: 'Ana María' }));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.user-menu-button').textContent).toContain('Ana María');
  });
});

describe('App: barra superior', () => {
  async function create(current: User | null) {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal(current).asReadonly(), loading: signal(false),
          isAuthenticated: () => current !== null } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('con sesión muestra el menú de usuario en todas las pantallas', async () => {
    const el = await create(testUser('ana'));
    expect(el.querySelector('.app-bar app-user-menu .user-menu-button')).not.toBeNull();
    expect(el.querySelector('router-outlet')).not.toBeNull();
  });

  it('sin sesión (pantalla de acceso) no hay barra', async () => {
    const el = await create(null);
    expect(el.querySelector('.app-bar')).toBeNull();
    expect(el.querySelector('router-outlet')).not.toBeNull();
  });
});
