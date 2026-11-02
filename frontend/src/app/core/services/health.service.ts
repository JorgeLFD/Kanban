import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, of } from 'rxjs';

export type HealthStatus = 'UP' | 'DOWN' | 'UNKNOWN';

export interface HealthComponent {
  status: HealthStatus;
  details?: Record<string, unknown>;
}

export interface HealthResponse {
  status: HealthStatus;
  components?: Record<string, HealthComponent>;
}

@Injectable({
  providedIn: 'root'
})
export class HealthService {
  private readonly http = inject(HttpClient);

  // URL relativa: funciona gracias al proxy de desarrollo (proxy.conf.json).
  // Angular redirige /actuator/** a http://localhost:8080 durante el desarrollo.
  private readonly healthUrl = '/actuator/health';

  /**
   * Consulta el endpoint de salud del backend.
   * En caso de error de red o HTTP, devuelve { status: 'DOWN' }
   * para que el componente siempre reciba un valor con el que actualizar la UI.
   */
  checkHealth(): Observable<HealthResponse> {
    return this.http.get<HealthResponse>(this.healthUrl).pipe(
      catchError(() => of({ status: 'DOWN' as HealthStatus }))
    );
  }
}
