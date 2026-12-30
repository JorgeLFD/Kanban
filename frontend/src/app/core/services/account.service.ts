import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { AuthService, User, UserPreferences } from './auth.service';

/**
 * «Mi cuenta»: el usuario con sesión cambia sus datos y sus opciones (docs/mi-cuenta-diseno-tecnico.md §2). El
 * servidor saca siempre el usuario de la sesión; tras guardar, el usuario nuevo pasa a {@link AuthService} para que
 * se vea al momento.
 */
@Injectable({ providedIn: 'root' })
export class AccountService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  updateDisplayName(displayName: string): Observable<User> {
    return this.http.put<User>('/api/users/me', { displayName })
      .pipe(tap(user => this.auth.updateUser(user)));
  }

  updatePreferences(preferences: UserPreferences): Observable<User> {
    return this.http.put<User>('/api/users/me/preferences', preferences)
      .pipe(tap(user => this.auth.updateUser(user)));
  }

  /** Cambia la contraseña; el servidor cierra las demás sesiones del usuario y conserva esta. */
  changePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.http.post<void>('/api/users/me/password', { currentPassword, newPassword });
  }
}
