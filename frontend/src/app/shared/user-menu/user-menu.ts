import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CdkMenu, CdkMenuItem, CdkMenuTrigger } from '@angular/cdk/menu';
import { AuthService } from '../../core/services/auth.service';

/**
 * Menú propio del usuario con sesión, arriba a la derecha en todas las pantallas con sesión («Mi cuenta», P3): «Mi
 * cuenta», «Administrar usuarios» (solo ADMIN) y «Cerrar sesión». El menú del CDK se abre y recorre con el teclado
 * y devuelve el foco al botón al cerrarse.
 */
@Component({
  selector: 'app-user-menu',
  standalone: true,
  imports: [RouterLink, CdkMenuTrigger, CdkMenu, CdkMenuItem],
  templateUrl: './user-menu.html',
  styleUrl: './user-menu.scss'
})
export class UserMenuComponent {
  readonly auth = inject(AuthService);

  logout(): void {
    this.auth.logout().subscribe({
      error: () => {
        // AuthService ya limpia el estado y vuelve al acceso aunque falle el servidor.
      }
    });
  }
}
