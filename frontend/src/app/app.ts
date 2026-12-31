import { Component, inject } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from './core/services/auth.service';
import { BreadcrumbService } from './core/services/breadcrumb.service';
import { LogoComponent } from './shared/logo/logo';
import { UserMenuComponent } from './shared/user-menu/user-menu';
import { ToastsComponent } from './shared/toasts/toasts';

@Component({
  imports: [RouterOutlet, RouterLink, LogoComponent, UserMenuComponent, ToastsComponent],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  protected readonly breadcrumb = inject(BreadcrumbService);
}
