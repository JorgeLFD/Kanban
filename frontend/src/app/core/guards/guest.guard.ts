import { inject } from '@angular/core';
import { CanMatchFn } from '@angular/router';
import { toObservable } from '@angular/core/rxjs-interop';
import { filter, map, take } from 'rxjs/operators';
import { AuthService } from '../services/auth.service';

/**
 * Rutas solo para quien no tiene sesión: la página de presentación (rediseño visual §4.1). Es un {@code canMatch}: si
 * hay sesión la ruta no encaja y el router sigue con la siguiente que tenga la misma dirección (la lista de tableros).
 * Como {@code authGuard}, espera a que termine la comprobación inicial de la sesión.
 */
export const guestGuard: CanMatchFn = () => {
  const authService = inject(AuthService);
  return toObservable(authService.state).pipe(
    filter(state => state !== 'unknown'),
    take(1),
    map(state => state !== 'authenticated')
  );
};
