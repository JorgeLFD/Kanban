import { Injectable, inject, signal, computed } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Observable, catchError, tap, throwError, of, map } from 'rxjs';
import { Router } from '@angular/router';

/** Opciones de la interfaz guardadas en el servidor con el usuario («Mi cuenta»). */
export interface UserPreferences {
  /** Accesibilidad: mostrar las flechas ← ↑ ↓ → de las tarjetas. Desactivada por defecto. */
  showMoveArrows: boolean;
}

export interface User {
  id: string;
  username: string;
  displayName: string;
  role: 'ADMIN' | 'USER';
  active: boolean;
  createdAt: string;
  preferences: UserPreferences;
}

export type AuthState = 'unknown' | 'authenticated' | 'unauthenticated';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  // Señales privadas — la fuente de verdad del estado de autenticación.
  // 'unknown' significa que todavía no hemos comprobado si hay sesión activa
  // (estado inicial al arrancar la aplicación).
  private readonly _state = signal<AuthState>('unknown');
  private readonly _user = signal<User | null>(null);
  private readonly _loading = signal<boolean>(false);

  // Señales públicas de solo lectura
  readonly state = this._state.asReadonly();
  readonly user = this._user.asReadonly();
  readonly loading = this._loading.asReadonly();

  // Señales derivadas (computed)
  readonly isAuthenticated = computed(() => this._state() === 'authenticated');
  readonly isUnknown = computed(() => this._state() === 'unknown');

  /**
   * Comprueba si existe una sesión activa en el servidor.
   * Se llama al inicializar la aplicación.
   * Distingue 401 (no autenticado) de errores de red o 5xx.
   */
  checkSession(): Observable<User | null> {
    this._loading.set(true);
    return this.http.get<User>('/api/auth/me', { withCredentials: true }).pipe(
      tap(user => {
        this._user.set(user);
        this._state.set('authenticated');
        this._loading.set(false);
      }),
      map(user => user),
      catchError((error: HttpErrorResponse) => {
        this._loading.set(false);
        if (error.status === 401) {
          // No hay sesión activa — estado normal, no un error
          this._state.set('unauthenticated');
          this._user.set(null);
          return of(null);
        }
        // Error de red o del servidor (5xx, timeout...): establecemos 'unauthenticated'.
        // Consecuencia: si el servidor falla al arrancar la app, el usuario ve la pantalla
        // de login. Es una decisión conservadora que se puede revisar si el equipo prefiere
        // mostrar una pantalla de error en lugar de redirigir al login en estos casos.
        this._state.set('unauthenticated');
        this._user.set(null);
        return of(null);
      })
    );
  }

  /**
   * Inicia sesión con usuario y contraseña.
   * Spring Security regenera la sesión tras el login,
   * por lo que la cookie XSRF-TOKEN también se renueva.
   */
  login(username: string, password: string): Observable<User> {
    this._loading.set(true);
    return this.http.post<User>(
      '/api/auth/login',
      { username, password },
      { withCredentials: true }
    ).pipe(
      tap(user => {
        this._user.set(user);
        this._state.set('authenticated');
        this._loading.set(false);
      }),
      catchError((error: HttpErrorResponse) => {
        this._loading.set(false);
        return throwError(() => error);
      })
    );
  }

  /**
   * Cierra la sesión en el servidor y limpia el estado local.
   * El token XSRF se envía automáticamente por Angular HttpClient
   * leyendo la cookie XSRF-TOKEN.
   */
  logout(): Observable<void> {
    this._loading.set(true);
    return this.http.post<void>(
      '/api/auth/logout',
      {},
      { withCredentials: true }
    ).pipe(
      tap(() => {
        this._user.set(null);
        this._state.set('unauthenticated');
        this._loading.set(false);
        this.navigateToLogin();
      }),
      catchError((error: HttpErrorResponse) => {
        this._loading.set(false);
        // Aunque el logout falle en el servidor, limpiamos el estado local
        // para no mantener al usuario en un estado autenticado incorrecto.
        this._user.set(null);
        this._state.set('unauthenticated');
        this.navigateToLogin();
        return throwError(() => error);
      })
    );
  }

  /**
   * El servidor devolvió el usuario con sus datos cambiados desde «Mi cuenta» (nombre u opciones): se ve al momento
   * en todas las pantallas que lo leen (menú de usuario, flechas del tablero).
   */
  updateUser(user: User): void {
    this._user.set(user);
  }

  /**
   * La sesión del servidor ya no existe (por ejemplo, se reinició o caducó): se limpia el estado local y se vuelve al
   * acceso. No llama al servidor, porque no hay sesión que cerrar.
   */
  sessionExpired(): void {
    this._user.set(null);
    this._state.set('unauthenticated');
    this.navigateToLogin();
  }

  /**
   * La navegación es posterior a la operación de autenticación y no debe
   * cambiar su resultado. Se consume tanto el resultado booleano como el
   * rechazo de la promesa para evitar promesas no gestionadas.
   */
  private navigateToLogin(): void {
    this.router.navigate(['/login']).then(navigated => {
      if (!navigated) {
        // La operación de logout ya terminó; una navegación cancelada no
        // debe convertirla en un error ni restaurar la sesión local.
      }
    }, () => {
      // Un fallo de navegación no debe ocultar el resultado del logout.
    });
  }
}
