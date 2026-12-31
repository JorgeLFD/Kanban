import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import {
  AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators
} from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { screenBreadcrumb } from '../../core/services/breadcrumb.service';
import { AccountService } from '../../core/services/account.service';
import { ApiErrorService } from '../../core/services/api-error.service';
import { ToastService } from '../../core/services/toast.service';

/** La nueva contraseña y su repetición coinciden (P5). */
export const passwordsMatch: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const next = group.get('newPassword')?.value;
  const repeat = group.get('repeatPassword')?.value;
  return next && repeat && next !== repeat ? { mismatch: true } : null;
};

export const PASSWORD_CHANGED_MESSAGE = 'Contraseña cambiada. Se han cerrado tus sesiones en otros dispositivos.';

/**
 * «Mi cuenta» (docs/mi-cuenta-especificacion.md): nombre visible, contraseña y opciones de la interfaz. Cada apartado
 * se guarda por separado y muestra su propio mensaje. No muestra el correo (P1). El ADMIN no ve las opciones (P2).
 */
@Component({
  selector: 'app-account',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './account.html',
  styleUrl: './account.scss'
})
export class AccountComponent {
  private readonly auth = inject(AuthService);
  private readonly account = inject(AccountService);
  private readonly apiError = inject(ApiErrorService);
  private readonly toast = inject(ToastService);

  readonly user = this.auth.user;

  constructor() {
    // Ruta de la barra superior: «Tableros › Mi cuenta».
    screenBreadcrumb()([{ label: 'Mi cuenta' }]);
  }
  readonly showPreferences = computed(() => this.user()?.role === 'USER');

  readonly nameForm = new FormGroup({
    displayName: new FormControl(this.user()?.displayName ?? '', {
      nonNullable: true, validators: [Validators.required, Validators.maxLength(100), Validators.pattern(/\S/)]
    })
  });
  readonly nameSaving = signal(false);

  readonly passwordForm = new FormGroup({
    currentPassword: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    newPassword: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(8)] }),
    repeatPassword: new FormControl('', { nonNullable: true, validators: [Validators.required] })
  }, { validators: passwordsMatch });
  readonly passwordSaving = signal(false);
  /** La contraseña actual no es correcta: se dice junto a su campo. */
  readonly wrongCurrentPassword = signal(false);

  readonly arrowsSaving = signal(false);

  saveName(): void {
    this.nameForm.markAllAsTouched();
    if (this.nameForm.invalid || this.nameSaving()) return;
    this.nameSaving.set(true);
    this.account.updateDisplayName(this.nameForm.getRawValue().displayName.trim()).subscribe({
      next: user => {
        this.nameSaving.set(false);
        this.nameForm.reset({ displayName: user.displayName });
        this.toast.success('Nombre guardado.');
      },
      error: (err: HttpErrorResponse) => {
        this.nameSaving.set(false);
        this.toast.error(this.apiError.getMessage(err));
      }
    });
  }

  changePassword(): void {
    this.passwordForm.markAllAsTouched();
    if (this.passwordForm.invalid || this.passwordSaving()) return;
    const { currentPassword, newPassword } = this.passwordForm.getRawValue();
    this.passwordSaving.set(true);
    this.wrongCurrentPassword.set(false);
    this.account.changePassword(currentPassword, newPassword).subscribe({
      next: () => {
        this.passwordSaving.set(false);
        this.passwordForm.reset();
        this.toast.success(PASSWORD_CHANGED_MESSAGE);
      },
      error: (err: HttpErrorResponse) => {
        this.passwordSaving.set(false);
        if (this.apiError.hasCode(err, 'WRONG_CURRENT_PASSWORD')) {
          this.wrongCurrentPassword.set(true);
          return;
        }
        this.toast.error(this.apiError.getMessage(err));
      }
    });
  }

  /** La casilla se guarda al marcarla; si falla, vuelve a su valor anterior. */
  setShowMoveArrows(event: Event): void {
    const checkbox = event.target as HTMLInputElement;
    const value = checkbox.checked;
    this.arrowsSaving.set(true);
    this.account.updatePreferences({ showMoveArrows: value }).subscribe({
      next: () => {
        this.arrowsSaving.set(false);
        this.toast.success(value ? 'Las tarjetas mostrarán las flechas.' : 'Las tarjetas ya no mostrarán las flechas.');
      },
      error: (err: HttpErrorResponse) => {
        this.arrowsSaving.set(false);
        checkbox.checked = !value;
        this.toast.error(this.apiError.getMessage(err));
      }
    });
  }

  /** Al escribir de nuevo en la contraseña actual se quita el aviso de que no era correcta. */
  clearWrongCurrentPassword(): void {
    this.wrongCurrentPassword.set(false);
  }
}
