import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';

@Component({
  selector: 'app-home',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './home.html',
  styleUrl: './home.scss'
})
export class HomeComponent {
  readonly authService = inject(AuthService);

  logout(): void {
    this.authService.logout().subscribe({
      error: () => {
        // El servicio ya maneja la navegacion y limpieza del estado
        // incluso en caso de error. No hay accion adicional aqui.
      }
    });
  }
}
