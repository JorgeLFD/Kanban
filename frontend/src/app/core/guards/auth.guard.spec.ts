import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { provideRouter } from '@angular/router';
import { signal, computed } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { vi } from 'vitest';
import { authGuard } from './auth.guard';
import { AuthService, AuthState } from '../services/auth.service';

describe('authGuard', () => {
  let stateSignal: ReturnType<typeof signal<AuthState>>;
  let mockAuthService: Partial<AuthService>;

  const executeGuard = () =>
    TestBed.runInInjectionContext(() =>
      authGuard(
        {} as ActivatedRouteSnapshot,
        {} as RouterStateSnapshot
      )
    );

  beforeEach(() => {
    stateSignal = signal<AuthState>('unknown');

    mockAuthService = {
      state: stateSignal.asReadonly(),
      user: signal(null).asReadonly(),
      loading: signal(false).asReadonly(),
      isAuthenticated: computed(() => stateSignal() === 'authenticated'),
      isUnknown: computed(() => stateSignal() === 'unknown'),
      checkSession: vi.fn(),
      login: vi.fn(),
      logout: vi.fn()
    };

    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: mockAuthService }
      ]
    });
  });

  it('should allow access when authenticated', async () => {
    stateSignal.set('authenticated');

    const result = executeGuard();
    const value = result instanceof Object && 'subscribe' in result
      ? await firstValueFrom(result as any)
      : result;

    expect(value).toBe(true);
  });

  it('should redirect to /login when unauthenticated', async () => {
    stateSignal.set('unauthenticated');

    const result = executeGuard();
    const value = result instanceof Object && 'subscribe' in result
      ? await firstValueFrom(result as any)
      : result;

    // El guard devuelve un UrlTree que contiene /login
    expect(value?.toString()).toContain('/login');
  });

  it('should wait for state to resolve from unknown before deciding', async () => {
    stateSignal.set('unknown');

    const resultObs = executeGuard() as any;

    // Lanzamos la promesa pero no esperamos todavia
    const promise = firstValueFrom(resultObs);

    // Resolvemos el estado: el guard ahora puede emitir
    stateSignal.set('authenticated');

    const value = await promise;
    expect(value).toBe(true);
  });
});
