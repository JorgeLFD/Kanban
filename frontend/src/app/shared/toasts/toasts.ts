import { Component, inject } from '@angular/core';
import { Toast, ToastService } from '../../core/services/toast.service';

const LABELS: Record<Toast['kind'], string> = { success: 'Hecho', warning: 'Atención', error: 'Error' };

/**
 * Pinta los avisos flotantes ({@link ToastService}) abajo a la derecha, por encima de todo y sin mover nada de la
 * pantalla. El de error se anuncia al momento (role="alert") y los demás sin interrumpir (role="status").
 */
@Component({
  selector: 'app-toasts',
  templateUrl: './toasts.html'
})
export class ToastsComponent {
  protected readonly toasts = inject(ToastService);

  protected label(toast: Toast): string {
    return LABELS[toast.kind];
  }
}
