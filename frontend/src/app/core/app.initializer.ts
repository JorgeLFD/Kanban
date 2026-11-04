import { inject } from '@angular/core';
import { AuthService } from './services/auth.service';
import { firstValueFrom } from 'rxjs';

/**
 * Inicializador de aplicación.
 *
 * Angular ejecuta esta función antes de renderizar cualquier componente.
 * Comprueba si existe una sesión activa llamando a /api/auth/me.
 *
 * De este modo:
 * - Si el usuario tenía sesión activa (cookie válida), se recupera su estado.
 * - Si no hay sesión, el estado queda como 'unauthenticated'.
 * - El guard authGuard espera a que el estado deje de ser 'unknown',
 *   lo que garantiza que no redirige al login antes de que termine esta
 *   comprobación.
 *
 * Usamos firstValueFrom para convertir el Observable en una Promise,
 * que es lo que APP_INITIALIZER espera (o una función que devuelva Promise).
 */
export function sessionInitializer(): () => Promise<unknown> {
  const authService = inject(AuthService);
  return () => firstValueFrom(authService.checkSession());
}
