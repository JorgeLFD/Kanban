import type { TaskColor } from '../core/services/board-api.service';

/** Una muestra del selector de color (Hito 3 §5): su código, su nombre y la variable de su tono (_tokens.scss). */
export interface TaskColorOption {
  code: TaskColor | null;
  label: string;
  cssVar: string;
}

/** «Sin color» primero y los 8 colores en el orden de la especificación. */
export const TASK_COLORS: readonly TaskColorOption[] = [
  { code: null, label: 'Sin color', cssVar: '--task-color-none' },
  { code: 'RED', label: 'Rojo', cssVar: '--task-color-red' },
  { code: 'ORANGE', label: 'Naranja', cssVar: '--task-color-orange' },
  { code: 'YELLOW', label: 'Amarillo', cssVar: '--task-color-yellow' },
  { code: 'GREEN', label: 'Verde', cssVar: '--task-color-green' },
  { code: 'TEAL', label: 'Turquesa', cssVar: '--task-color-teal' },
  { code: 'BLUE', label: 'Azul', cssVar: '--task-color-blue' },
  { code: 'PURPLE', label: 'Morado', cssVar: '--task-color-purple' },
  { code: 'PINK', label: 'Rosa', cssVar: '--task-color-pink' }
];

function option(color: TaskColor | null | undefined): TaskColorOption {
  return TASK_COLORS.find(c => c.code === (color ?? null)) ?? TASK_COLORS[0];
}

/** Valor de {@code --color-task} para la barrita de la tarjeta y de la ficha. Sin color, el gris claro (PO-1). */
export function taskColorValue(color: TaskColor | null | undefined): string {
  return `var(${option(color).cssVar})`;
}

/** Nombre del color en español («Verde», «Sin color»). */
export function taskColorLabel(color: TaskColor | null | undefined): string {
  return option(color).label;
}
