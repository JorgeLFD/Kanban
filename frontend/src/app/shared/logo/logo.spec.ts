import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signal } from '@angular/core';
import { LogoComponent } from './logo';
import { LoginComponent } from '../../features/auth/login/login';
import { AuthService } from '../../core/services/auth.service';

/**
 * El contorno de la banana es marrón muy oscuro (--color-logo-outline) en todas partes, también en el acceso, sobre
 * azul marino, donde antes era blanco (petición del PO, 31/12/2026). El entorno de pruebas no resuelve var(), así que
 * se comprueba qué variable usa cada trazo y que nadie la cambia por el camino.
 */
describe('LogoComponent', () => {
  it('la piel y el rabo se perfilan con el color del contorno del logotipo, sin otra variable que lo cambie', async () => {
    await TestBed.configureTestingModule({ imports: [LogoComponent] }).compileComponents();
    const fixture = TestBed.createComponent(LogoComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    for (const part of ['.peel', '.stem']) {
      expect(getComputedStyle(el.querySelector(part)!).stroke).toBe('var(--color-logo-outline)');
    }
  });

  it('en el acceso, sobre azul marino, el contorno no cambia de color', async () => {
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [provideRouter([]), { provide: AuthService, useValue: { user: signal(null).asReadonly(), isAuthenticated: () => false } }]
    }).compileComponents();
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    el.style.setProperty('--color-logo-outline', 'rgb(58, 36, 20)');
    for (const logo of el.querySelectorAll('app-logo .peel')) {
      expect(getComputedStyle(logo).getPropertyValue('--color-logo-outline').trim()).toBe('rgb(58, 36, 20)');
    }
    expect(el.querySelectorAll('app-logo .peel').length).toBeGreaterThan(0);
  });
});
