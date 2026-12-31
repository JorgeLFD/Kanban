const DAY = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short', year: 'numeric' });

/** Fecha corta en español: «21 dic 2026» (rediseño visual §3). Vacío si no hay fecha o no se entiende. */
export function formatDay(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return DAY.format(date);
}

const DAY_TIME = new Intl.DateTimeFormat('es-ES', {
  day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'
});

/** Fecha y hora en español: «21 dic 2026, 16:14», en la hora de quien mira. Vacío si no hay fecha o no se entiende. */
export function formatDayTime(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return DAY_TIME.format(date);
}
