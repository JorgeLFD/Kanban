import type { TaskPriority } from '../core/services/board-api.service';

/** Una opción del selector de prioridad (Hito 3 §6). */
export interface TaskPriorityOption {
  code: TaskPriority;
  label: string;
}

/** De menos a más, como en la especificación. */
export const TASK_PRIORITIES: readonly TaskPriorityOption[] = [
  { code: 'LOW', label: 'Baja' },
  { code: 'MEDIUM', label: 'Media' },
  { code: 'HIGH', label: 'Alta' },
  { code: 'URGENT', label: 'Urgente' }
];

/** Nombre de la prioridad en español («Alta»). */
export function taskPriorityLabel(priority: TaskPriority): string {
  return TASK_PRIORITIES.find(p => p.code === priority)?.label ?? 'Media';
}

/** En la tarjeta solo se ven alta y urgente, para no llenar todas de «media» (PO 13). */
export function showsPriorityOnCard(priority: TaskPriority): boolean {
  return priority === 'HIGH' || priority === 'URGENT';
}
