import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { LandingComponent } from './landing';
import { AuthService, AuthState } from '../../core/services/auth.service';
import { guestGuard } from '../../core/guards/guest.guard';
import { authGuard } from '../../core/guards/auth.guard';

/** Página de presentación (rediseño visual §4.1, R1). */
describe('LandingComponent', () => {
  async function create() {
    await TestBed.configureTestingModule({ imports: [LandingComponent], providers: [provideRouter([])] }).compileComponents();
    const fixture = TestBed.createComponent(LandingComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('dice qué es, lleva al acceso con «Entrar» y explica cómo conseguir una cuenta', async () => {
    const el = await create();
    expect(el.querySelector('h1')!.textContent!.trim()).toBe('Organiza tu trabajo de forma sencilla');
    expect(el.querySelector('.lead')!.textContent).toContain('Un tablero Kanban rápido, flexible e intuitivo para ti y tu equipo.');
    const enter = [...el.querySelectorAll('a')].filter(a => a.textContent!.trim() === 'Entrar');
    expect(enter.length).toBeGreaterThan(0);
    expect(enter.every(a => a.getAttribute('href') === '/login')).toBe(true);
    expect(el.textContent).toContain('Pídela a quien administra Kanbanana en tu equipo');
  });

  it('lleva el nombre Kanbanana con «banana» resaltado y el logotipo, que es decorativo', async () => {
    const el = await create();
    const name = el.querySelector('.wordmark-name')!;
    expect(name.textContent!.trim()).toBe('Kanbanana');
    expect(name.querySelector('.brand-word')!.textContent).toBe('banana');
    const logo = el.querySelector('.wordmark app-logo svg')!;
    expect(logo.getAttribute('aria-hidden')).toBe('true');
    expect(logo.querySelector('.sparkles')).not.toBeNull();
    expect(el.querySelector('.landing-footer')!.textContent).toContain('Kanbanana');
  });

  it('el tablero dibujado tiene una tarjeta suelta, fuera de las columnas, y el hueco donde caerá', async () => {
    const el = await create();
    const floating = el.querySelectorAll('.art-floating');
    expect(floating).toHaveLength(1);
    expect(floating[0].parentElement!.classList).toContain('board-art');
    expect(floating[0].querySelector('.art-pill')).not.toBeNull();
    expect(el.querySelectorAll('.art-drop')).toHaveLength(1);
    expect(el.querySelector('.art-drop')!.closest('.art-doing')).not.toBeNull();
    const heads = [...el.querySelectorAll('.art-column-head')].map(h => h.textContent!.replace(/\d/g, '').trim());
    expect(heads).toEqual(['Por hacer', 'En curso', 'Hecho']);
  });

  it('presenta solo lo que la aplicación ya hace', async () => {
    const el = await create();
    const titles = [...el.querySelectorAll('.features h3')].map(h => h.textContent!.trim());
    expect(titles).toEqual(['Columnas y swimlanes', 'Límites WIP', 'Cambios al momento', 'Miembros y permisos', 'Archivo']);
    const text = el.textContent!.toLowerCase();
    for (const missing of ['comentario', 'prioridad', 'fecha límite', 'calendario', 'registr']) {
      expect(text).not.toContain(missing);
    }
  });

  it('el tablero dibujado es una sola imagen para los lectores de pantalla', async () => {
    const el = await create();
    const art = el.querySelector('.board-art')!;
    expect(art.getAttribute('role')).toBe('img');
    expect(art.getAttribute('aria-label')).toContain('Ejemplo de tablero');
    expect(art.querySelectorAll('.art-column')).toHaveLength(3);
  });
});

/** La dirección principal: presentación sin sesión, lista de tableros con sesión (guestGuard, rediseño visual §3). */
describe('Ruta principal', () => {
  @Component({ template: 'lista de tableros' })
  class FakeHome {}

  @Component({ template: 'acceso' })
  class FakeLogin {}

  async function navigate(state: AuthState, url: string) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: '', pathMatch: 'full', component: LandingComponent, canMatch: [guestGuard] },
          { path: '', component: FakeHome, canActivate: [authGuard] },
          { path: 'login', component: FakeLogin },
          { path: 'boards/:id', component: FakeHome, canActivate: [authGuard] }
        ]),
        { provide: AuthService, useValue: { state: signal(state).asReadonly() } }
      ]
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    return harness;
  }

  it('sin sesión, «/» es la presentación', async () => {
    const harness = await navigate('unauthenticated', '/');
    expect(harness.routeNativeElement!.querySelector('.hero')).not.toBeNull();
  });

  it('con sesión, «/» es la lista de tableros', async () => {
    const harness = await navigate('authenticated', '/');
    expect(harness.routeNativeElement!.textContent).toContain('lista de tableros');
    expect(harness.routeNativeElement!.querySelector('.hero')).toBeNull();
  });

  it('sin sesión, un enlace a un tablero sigue llevando al acceso', async () => {
    const harness = await navigate('unauthenticated', '/boards/b1');
    expect(harness.routeNativeElement!.textContent).toContain('acceso');
  });
});
