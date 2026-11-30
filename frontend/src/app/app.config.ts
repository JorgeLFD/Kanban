import {
  ApplicationConfig,
  provideBrowserGlobalErrorListeners,
  provideAppInitializer
} from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import {
  provideHttpClient,
  withXsrfConfiguration
} from '@angular/common/http';
import { routes } from './app.routes';
import { sessionInitializer } from './core/app.initializer';

// Angular HttpClient con soporte XSRF nativo.
// withXsrfConfiguration le indica a Angular que:
//   - lea el token CSRF desde la cookie "XSRF-TOKEN" (escrita por Spring Security)
//   - lo envíe en la cabecera "X-XSRF-TOKEN" (que Spring Security espera)
// Este mecanismo coincide exactamente con CookieCsrfTokenRepository de Spring.
// Desde Angular 22 HttpClient usa la Fetch API del navegador por defecto (antes hacia falta withFetch()).
export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(
      withXsrfConfiguration({
        cookieName: 'XSRF-TOKEN',
        headerName: 'X-XSRF-TOKEN'
      })
    ),
    // provideAppInitializer ejecuta sessionInitializer antes de renderizar
    // cualquier componente. Garantiza que el estado de autenticación
    // está resuelto cuando el guard evalúa si permitir el acceso.
    provideAppInitializer(sessionInitializer)
  ]
};

