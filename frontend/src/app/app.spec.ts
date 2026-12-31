import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { App } from './app';
import { AuthService } from './core/services/auth.service';
import { BreadcrumbService } from './core/services/breadcrumb.service';
import { testUser } from './features/boards/test-boards';

describe('App', () => {
  async function create(authenticated = false) {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal(authenticated ? testUser('ana') : null).asReadonly(),
          loading: signal(false), isAuthenticated: () => authenticated } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    return fixture;
  }

  it('should create the app', async () => {
    const fixture = await create();
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should contain a router-outlet', async () => {
    const fixture = await create();
    expect((fixture.nativeElement as HTMLElement).querySelector('router-outlet')).not.toBeNull();
  });

  it('monta los avisos flotantes, con sesión y sin ella (p. ej. al caducar la sesión)', async () => {
    expect((await create()).nativeElement.querySelector('app-toasts section.toasts')).not.toBeNull();
    TestBed.resetTestingModule();
    expect((await create(true)).nativeElement.querySelector('app-toasts section.toasts')).not.toBeNull();
  });

  /** Barra superior con sesión (rediseño visual §3): logotipo que lleva a los tableros y ruta de navegación. */
  describe('barra superior', () => {
    function crumbs(el: HTMLElement): string[] {
      return [...el.querySelectorAll('.breadcrumb li')].map(li => li.textContent!.trim());
    }

    it('el logotipo lleva a la lista de tableros y dice adónde va', async () => {
      const el: HTMLElement = (await create(true)).nativeElement;
      const brand = el.querySelector('.app-bar a.app-brand')!;
      expect(brand.getAttribute('href')).toBe('/');
      expect(brand.getAttribute('aria-label')).toBe('Kanbanana: ir a tus tableros');
      expect(brand.querySelector('app-logo svg')!.getAttribute('aria-hidden')).toBe('true');
      expect(brand.querySelector('.app-brand-name')!.textContent).toBe('Kanbanana');
      expect(brand.querySelector('app-logo .sparkles')).toBeNull();
    });

    it('en la lista, «Tableros» es la página actual', async () => {
      const el: HTMLElement = (await create(true)).nativeElement;
      expect(crumbs(el)).toEqual(['Tableros']);
      expect(el.querySelector('.breadcrumb [aria-current="page"]')!.textContent).toBe('Tableros');
      expect(el.querySelector('.breadcrumb a')).toBeNull();
    });

    it('muestra los tramos de la pantalla: los anteriores son enlaces y el último es la página actual', async () => {
      const fixture = await create(true);
      const el: HTMLElement = fixture.nativeElement;
      TestBed.inject(BreadcrumbService).set([{ label: 'Sprint 48', link: ['/boards', 'b1'] }, { label: 'Archivo' }]);
      fixture.detectChanges();
      expect(crumbs(el)).toEqual(['Tableros', 'Sprint 48', 'Archivo']);
      const links = [...el.querySelectorAll('.breadcrumb a')].map(a => [a.textContent, a.getAttribute('href')]);
      expect(links).toEqual([['Tableros', '/'], ['Sprint 48', '/boards/b1']]);
      expect(el.querySelector('.breadcrumb [aria-current="page"]')!.textContent).toBe('Archivo');

      TestBed.inject(BreadcrumbService).clear();
      fixture.detectChanges();
      expect(crumbs(el)).toEqual(['Tableros']);
    });

    it('el último tramo nunca es un enlace, aunque la pantalla le ponga uno', async () => {
      const fixture = await create(true);
      const el: HTMLElement = fixture.nativeElement;
      TestBed.inject(BreadcrumbService).set([{ label: 'Sprint 48', link: ['/boards', 'b1'] }]);
      fixture.detectChanges();
      expect([...el.querySelectorAll('.breadcrumb a')].map(a => a.textContent)).toEqual(['Tableros']);
      expect(el.querySelector('.breadcrumb [aria-current="page"]')!.textContent).toBe('Sprint 48');
    });

    it('sin sesión no hay barra', async () => {
      const el: HTMLElement = (await create(false)).nativeElement;
      expect(el.querySelector('.app-bar')).toBeNull();
    });
  });
});
