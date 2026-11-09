import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';
import { map, filter, take } from 'rxjs/operators';
import { toObservable } from '@angular/core/rxjs-interop';

/**
 * Guard funcional que protege rutas exclusivas de administradores.
 *
 * Espera a que el estado de autenticacion sea conocido, luego:
 * - Si el usuario es ADMIN, permite el acceso.
 * - Si no esta autenticado, redirige a /login.
 * - Si esta autenticado pero no es ADMIN, redirige a la raiz.
 *
 * La seguridad real la aplica siempre el backend mediante @PreAuthorize.
 * Este guard solo mejora la experiencia de usuario.
 */
export const adminGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  return toObservable(authService.state).pipe(
    filter(state => state !== 'unknown'),
    take(1),
    map(state => {
      if (state !== 'authenticated') {
        return router.createUrlTree(['/login']);
      }
      const user = authService.user();
      if (user?.role === 'ADMIN') {
        return true;
      }
      return router.createUrlTree(['/']);
    })
  );
};