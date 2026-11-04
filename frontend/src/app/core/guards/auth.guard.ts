import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { map, filter, take } from 'rxjs/operators';
import { toObservable } from '@angular/core/rxjs-interop';

/**
 * Guard funcional de Angular (patrón moderno, sin clases).
 *
 * Protege rutas privadas:
 * - Si el estado de autenticación es 'unknown', espera a que termine
 *   la comprobación inicial de sesión antes de tomar una decisión.
 * - Si está autenticado, permite el acceso.
 * - Si no está autenticado, redirige a /login.
 *
 * IMPORTANTE: este guard no es el mecanismo de seguridad real.
 * La autorización la aplica siempre el backend. El guard solo mejora
 * la experiencia de usuario evitando mostrar pantallas privadas.
 */
export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  // Convertimos la señal de estado a un Observable para poder
  // usar operadores reactivos. Esperamos a que deje de ser 'unknown'.
  return toObservable(authService.state).pipe(
    filter(state => state !== 'unknown'),
    take(1),
    map(state => {
      if (state === 'authenticated') {
        return true;
      }
      return router.createUrlTree(['/login']);
    })
  );
};
