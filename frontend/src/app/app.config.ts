import {
  ApplicationConfig,
  provideBrowserGlobalErrorListeners,
  APP_INITIALIZER
} from '@angular/core';
import { provideRouter } from '@angular/router';
import {
  provideHttpClient,
  withFetch,
  withXsrfConfiguration
} from '@angular/common/http';
import { routes } from './app.routes';
import { sessionInitializer } from './core/app.initializer';

// Angular HttpClient con soporte XSRF nativo.
// withXsrfConfiguration le indica a Angular que:
//   - lea el token CSRF desde la cookie "XSRF-TOKEN" (escrita por Spring Security)
//   - lo envíe en la cabecera "X-XSRF-TOKEN" (que Spring Security espera)
// Este mecanismo coincide exactamente con CookieCsrfTokenRepository de Spring.
// withFetch usa la Fetch API del navegador en lugar de XMLHttpRequest.
export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    provideHttpClient(
      withFetch(),
      withXsrfConfiguration({
        cookieName: 'XSRF-TOKEN',
        headerName: 'X-XSRF-TOKEN'
      })
    ),
    // APP_INITIALIZER ejecuta sessionInitializer() antes de renderizar
    // cualquier componente. Garantiza que el estado de autenticación
    // está resuelto cuando el guard evalúa si permitir el acceso.
    {
      provide: APP_INITIALIZER,
      useFactory: sessionInitializer,
      multi: true
    }
  ]
};

