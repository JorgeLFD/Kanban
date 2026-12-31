import { TestBed } from '@angular/core/testing';
import { Toast, ToastService } from './toast.service';

/** Pruebas: el último aviso flotante que ha salido (o undefined). */
export function lastToast(): Toast | undefined {
  return TestBed.inject(ToastService).toasts().at(-1);
}

/** Pruebas: todos los avisos flotantes que se ven ahora. */
export function toasts(): readonly Toast[] {
  return TestBed.inject(ToastService).toasts();
}
