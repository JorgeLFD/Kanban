import { Routes } from '@angular/router';
import { HomeComponent } from './features/home/home';
import { LoginComponent } from './features/auth/login/login';
import { authGuard } from './core/guards/auth.guard';
import { adminGuard } from './core/guards/admin.guard';
import { guestGuard } from './core/guards/guest.guard';

export const routes: Routes = [
  // La direccion principal: sin sesion, la pagina de presentacion; con sesion no encaja y sigue a la lista de tableros.
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () => import('./features/landing/landing').then(m => m.LandingComponent),
    canMatch: [guestGuard]
  },
  {
    path: '',
    component: HomeComponent,
    canActivate: [authGuard]
  },
  {
    path: 'boards/:boardId/archive',
    loadComponent: () =>
      import('./features/boards/task-archive').then(m => m.TaskArchiveComponent),
    canActivate: [authGuard]
  },
  {
    path: 'boards/:boardId',
    loadComponent: () =>
      import('./features/boards/board-page').then(m => m.BoardPageComponent),
    canActivate: [authGuard]
  },
  {
    path: 'account',
    loadComponent: () =>
      import('./features/account/account').then(m => m.AccountComponent),
    canActivate: [authGuard]
  },
  {
    path: 'login',
    component: LoginComponent
  },
  {
    path: 'admin/users',
    loadComponent: () =>
      import('./features/admin/users/user-list').then(m => m.UserListComponent),
    canActivate: [adminGuard]
  },
  {
    path: 'set-password',
    loadComponent: () =>
      import('./features/auth/set-password/set-password').then(m => m.SetPasswordComponent)
  },
  { path: '**', redirectTo: '' }
];