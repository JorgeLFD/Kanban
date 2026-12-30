import { Component, inject, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ReactiveFormsModule, FormBuilder, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import {
  UserManagementService,
  UserAdminResponse,
  CreateUserRequest,
  UpdateUserRequest
} from '../../../core/services/user-management.service';
import { screenBreadcrumb } from '../../../core/services/breadcrumb.service';
import { ApiErrorService } from '../../../core/services/api-error.service';

@Component({
  selector: 'app-user-list',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterLink],
  templateUrl: './user-list.html',
  styleUrl: './user-list.scss'
})
export class UserListComponent implements OnInit {
  private readonly svc = inject(UserManagementService);
  /** Ruta de la barra superior: «Tableros › Administrar usuarios». */
  private readonly setBreadcrumb = screenBreadcrumb();
  private readonly fb = inject(FormBuilder);
  private readonly apiError = inject(ApiErrorService);

  users = signal<UserAdminResponse[]>([]);
  loading = signal(false);
  error = signal<string | null>(null);
  successMsg = signal<string | null>(null);
  showForm = signal(false);
  editingUser = signal<UserAdminResponse | null>(null);
  invitationToken = signal<string | null>(null);
  invitationUsername = signal<string | null>(null);

  form = this.fb.group({
    username: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(50)]],
    email: ['', [Validators.required, Validators.email]],
    displayName: ['', [Validators.required, Validators.maxLength(100)]],
    role: ['USER' as string, Validators.required]
  });

  ngOnInit(): void {
    this.setBreadcrumb([{ label: 'Administrar usuarios' }]);
    this.loadUsers();
  }

  loadUsers(): void {
    this.loading.set(true);
    this.error.set(null);
    this.svc.listAll().subscribe({
      next: (users) => { this.users.set(users); this.loading.set(false); },
      error: (err: HttpErrorResponse) => { this.error.set(this.apiError.getMessage(err)); this.loading.set(false); }
    });
  }

  openCreate(): void {
    this.editingUser.set(null);
    this.form.reset({ role: 'USER' });
    this.form.get('username')!.enable();
    this.form.get('role')!.enable();
    this.showForm.set(true);
    this.successMsg.set(null);
    this.invitationToken.set(null);
  }

  openEdit(user: UserAdminResponse): void {
    this.editingUser.set(user);
    this.form.patchValue({
      username: user.username,
      email: user.email,
      displayName: user.displayName,
      role: user.role
    });
    this.form.get('username')!.disable();
    this.form.get('role')!.disable();
    this.showForm.set(true);
    this.successMsg.set(null);
    this.invitationToken.set(null);
  }

  closeForm(): void {
    this.showForm.set(false);
    this.editingUser.set(null);
    this.invitationToken.set(null);
  }

  submit(): void {
    if (this.form.invalid) return;
    this.error.set(null);
    const editing = this.editingUser();
    if (editing) {
      const req: UpdateUserRequest = {
        email: this.form.value.email!,
        displayName: this.form.value.displayName!
      };
      this.svc.updateUser(editing.id, req).subscribe({
        next: () => { this.closeForm(); this.loadUsers(); this.successMsg.set('Usuario actualizado.'); },
        error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
      });
    } else {
      const req: CreateUserRequest = {
        username: this.form.value.username!,
        email: this.form.value.email!,
        displayName: this.form.value.displayName!,
        role: this.form.value.role as 'ADMIN' | 'USER'
      };
      this.svc.createUser(req).subscribe({
        next: (created) => {
          this.closeForm();
          this.loadUsers();
          this.successMsg.set('Usuario creado. Genera un token de invitacion para que pueda establecer su contrasena.');
          this.generateToken(created);
        },
        error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
      });
    }
  }

  toggleActive(user: UserAdminResponse): void {
    this.error.set(null);
    this.svc.setActive(user.id, !user.active).subscribe({
      next: () => this.loadUsers(),
      error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
    });
  }

  generateToken(user: UserAdminResponse): void {
    this.svc.generateInvitationToken(user.id).subscribe({
      next: (resp) => {
        this.invitationToken.set(resp.token);
        this.invitationUsername.set(resp.username);
        this.loadUsers();
      },
      error: (err: HttpErrorResponse) => this.error.set(this.apiError.getMessage(err))
    });
  }

  copyToken(): void {
    const token = this.invitationToken();
    if (!token) return;

    this.error.set(null);
    navigator.clipboard.writeText(token).then(() => {
      this.successMsg.set('Token copiado al portapapeles.');
    }, () => {
      this.error.set('No se pudo copiar el token. Cópialo manualmente.');
    });
  }
}