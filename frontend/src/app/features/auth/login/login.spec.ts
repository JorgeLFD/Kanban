import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { signal, computed } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { LoginComponent } from './login';
import { AuthService, AuthState, User } from '../../../core/services/auth.service';

const mockUser: User = {
  id: '11111111-1111-1111-1111-111111111111',
  username: 'testuser',
  displayName: 'Test User',
  role: 'USER',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  preferences: { showMoveArrows: false }
};

describe('LoginComponent', () => {
  let component: LoginComponent;
  let fixture: ComponentFixture<LoginComponent>;
  let loginFn: ReturnType<typeof vi.fn>;
  let mockAuthService: Partial<AuthService>;

  beforeEach(async () => {
    loginFn = vi.fn();

    mockAuthService = {
      state: signal<AuthState>('unauthenticated').asReadonly(),
      user: signal(null).asReadonly(),
      loading: signal(false).asReadonly(),
      isAuthenticated: computed(() => false),
      isUnknown: computed(() => false),
      login: loginFn as any,
      logout: vi.fn() as any,
      checkSession: vi.fn() as any
    };

    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: mockAuthService }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(LoginComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('se presenta como Kanbanana', () => {
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('h1')!.textContent!.trim()).toBe('Entra en Kanbanana');
    const brands = [...el.querySelectorAll('.brand')].map(b => b.textContent!.trim());
    expect(brands).toEqual(['Kanbanana', 'Kanbanana']);
  });

  it('el enlace «Volver» lleva a la presentación', () => {
    const back = (fixture.nativeElement as HTMLElement).querySelector('a.back-link')!;
    expect(back.textContent!.trim()).toBe('← Volver');
    expect(back.getAttribute('href')).toBe('/');
  });

  it('should render username and password fields', () => {
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('#username')).toBeTruthy();
    expect(compiled.querySelector('#password')).toBeTruthy();
  });

  it('should render submit button', () => {
    const compiled = fixture.nativeElement as HTMLElement;
    const button = compiled.querySelector('button[type="submit"]');
    expect(button).toBeTruthy();
    expect(button?.textContent?.trim()).toBe('Iniciar sesi\u00f3n');
  });

  it('should mark fields as touched and not call login when form is invalid', () => {
    loginFn.mockReturnValue(of(mockUser));

    component.onSubmit();

    expect(loginFn).not.toHaveBeenCalled();
    expect(component.username.touched).toBe(true);
    expect(component.password.touched).toBe(true);
  });

  it('should call login with form values when form is valid', () => {
    loginFn.mockReturnValue(of(mockUser));

    component.form.setValue({ username: 'testuser', password: 'secret' });
    component.onSubmit();

    expect(loginFn).toHaveBeenCalledWith('testuser', 'secret');
  });

  it('should show 401 error message on invalid credentials', () => {
    // El mock replica exactamente lo que devuelve el backend real:
    // un 401 con body { code, message } definido en GlobalExceptionHandler.
    const error = new HttpErrorResponse({
      status: 401,
      statusText: 'Unauthorized',
      error: {
        code: 'INVALID_CREDENTIALS',
        message: 'El usuario o la contrase\u00f1a no son correctos.'
      }
    });
    loginFn.mockReturnValue(throwError(() => error));

    component.form.setValue({ username: 'bad', password: 'wrong' });
    component.onSubmit();
    fixture.detectChanges();

    expect(component.errorMessage()).toContain('usuario o la contrase');
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('.alert-error')).toBeTruthy();
  });

  it('should show connection error message on status 0', () => {
    const error = new HttpErrorResponse({ status: 0, statusText: 'Unknown Error' });
    loginFn.mockReturnValue(throwError(() => error));

    component.form.setValue({ username: 'testuser', password: 'password' });
    component.onSubmit();
    fixture.detectChanges();

    expect(component.errorMessage()).toContain('No se puede conectar');
  });

  it('should not call login when already loading', () => {
    component.loading.set(true);
    component.form.setValue({ username: 'testuser', password: 'password' });
    component.onSubmit();

    expect(loginFn).not.toHaveBeenCalled();
  });

  it('should show loading text on button while request is in progress', () => {
    component.loading.set(true);
    fixture.detectChanges();

    const button = fixture.nativeElement.querySelector('button[type="submit"]') as HTMLButtonElement;
    expect(button.textContent?.trim()).toBe('Iniciando sesi\u00f3n...');
    expect(button.disabled).toBe(true);
  });
});

