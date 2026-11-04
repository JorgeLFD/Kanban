import { Component, OnInit, signal, inject } from '@angular/core';
import { HealthService, HealthStatus } from '../../core/services/health.service';
import { AuthService } from '../../core/services/auth.service';

type CheckState = 'idle' | 'checking' | 'done';

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [],
  templateUrl: './home.html',
  styleUrl: './home.scss'
})
export class HomeComponent implements OnInit {
  private readonly healthService = inject(HealthService);
  readonly authService = inject(AuthService);

  // Signals para el estado reactivo del componente
  checkState = signal<CheckState>('idle');
  backendStatus = signal<HealthStatus | null>(null);

  ngOnInit(): void {
    this.check();
  }

  check(): void {
    this.checkState.set('checking');
    this.backendStatus.set(null);

    this.healthService.checkHealth().subscribe(response => {
      this.backendStatus.set(response.status);
      this.checkState.set('done');
    });
  }

  logout(): void {
    this.authService.logout().subscribe({
      error: () => {
        // El servicio ya maneja la navegacion y limpieza del estado
        // incluso en caso de error. No hay accion adicional aqui.
      }
    });
  }

  get statusLabel(): string {
    if (this.checkState() === 'checking') return 'Comprobando conexion...';
    if (this.backendStatus() === 'UP') return 'Backend operativo';
    if (this.checkState() === 'done') return 'No se puede conectar con el backend';
    return '';
  }

  get isUp(): boolean {
    return this.backendStatus() === 'UP';
  }

  get isChecking(): boolean {
    return this.checkState() === 'checking';
  }
}
