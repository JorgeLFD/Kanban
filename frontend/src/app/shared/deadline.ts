import type { TaskDeadline, TaskResponse } from '../core/services/board-api.service';

/** Lo que la fecha límite necesita de una tarea. */
export type DeadlineTask = Pick<TaskResponse, 'dueDate' | 'dueAt' | 'archived'>;

/** Largo máximo de la nota de la fecha límite (Hito 3 §7). */
export const MAX_DUE_NOTE_LENGTH = 100;

/** Año más bajo que se toma por una fecha de verdad: mientras se teclea el año salen 0002, 0020 y 0202. */
const MIN_YEAR = 1000;
const MAX_YEAR = 9999;

const SHORT = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short' });
const SHORT_YEAR = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short', year: 'numeric' });
const TIME = new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit' });

/** «2027-03-15» como un día en la hora del ordenador (a las 00:00), o null si no es una fecha válida. */
function localDay(iso: string): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso);
  if (!match) return null;
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(year, month - 1, day);
  // new Date(2027, 1, 30) da el 2 de marzo: así se descartan los días que no existen.
  if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day) return null;
  return date;
}

/** Día y hora de la fecha límite en la hora del ordenador, o null sin fecha. */
function dueLocal(task: DeadlineTask): Date | null {
  if (task.dueAt) return new Date(task.dueAt);
  return task.dueDate ? localDay(task.dueDate) : null;
}

/**
 * Momento en que vence (diseño del Hito 3, §9.3): con hora, ese instante; sin hora, al terminar ese día en la hora del
 * ordenador de quien mira (las 00:00 del día siguiente). null sin fecha.
 */
export function dueMoment(task: DeadlineTask): number | null {
  if (task.dueAt) return new Date(task.dueAt).getTime();
  const day = task.dueDate ? localDay(task.dueDate) : null;
  if (!day) return null;
  return new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1).getTime();
}

/** Ya pasó el momento en que vence (Hito 3 §7). Las tareas archivadas no se marcan nunca. */
export function isOverdue(task: DeadlineTask, now: number): boolean {
  if (task.archived) return false;
  const moment = dueMoment(task);
  return moment !== null && now >= moment;
}

/** Fecha resumida de la tarjeta: «12 dic», o «12 dic 2027» si no es del año de {@code now}. Vacío sin fecha. */
export function formatDueShort(task: DeadlineTask, now: number): string {
  const due = dueLocal(task);
  if (!due) return '';
  return (due.getFullYear() === new Date(now).getFullYear() ? SHORT : SHORT_YEAR).format(due);
}

/** Fecha completa de la ficha: «12 dic 2026», o «12 dic 2026, 09:30» con hora. Vacío sin fecha. */
export function formatDueLong(task: DeadlineTask): string {
  const due = dueLocal(task);
  if (!due) return '';
  return task.dueAt ? `${SHORT_YEAR.format(due)}, ${TIME.format(due)}` : SHORT_YEAR.format(due);
}

function pad(value: number): string {
  return String(value).padStart(2, '0');
}

/** Valores de los campos de la ficha (fecha «2027-03-15» y hora «09:30», en la hora del ordenador). */
export function deadlineInputs(task: DeadlineTask): { date: string; time: string } {
  if (task.dueAt) {
    const at = new Date(task.dueAt);
    return {
      date: `${at.getFullYear()}-${pad(at.getMonth() + 1)}-${pad(at.getDate())}`,
      time: `${pad(at.getHours())}:${pad(at.getMinutes())}`
    };
  }
  return { date: task.dueDate ?? '', time: '' };
}

/**
 * Lo que se manda al elegir en los campos de la ficha (diseño §9.3): sin hora, el día ({@code date}); con hora, el
 * instante que forman la fecha y la hora en la hora del ordenador ({@code at}). null si la fecha no está completa
 * (vacía, un día que no existe o un año que aún se está tecleando) o la hora no se entiende.
 */
export function toDeadline(date: string, time: string): TaskDeadline | null {
  const day = localDay(date);
  if (!day || day.getFullYear() < MIN_YEAR || day.getFullYear() > MAX_YEAR) return null;
  if (!time) return { date };
  const match = /^(\d{2}):(\d{2})(?::\d{2}(?:\.\d+)?)?$/.exec(time);
  if (!match || Number(match[1]) > 23 || Number(match[2]) > 59) return null;
  const at = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(match[1]), Number(match[2]));
  return { at: at.toISOString() };
}

/** La fecha elegida es la que ya tiene la tarea: no hace falta mandarla. */
export function sameDeadline(task: DeadlineTask, deadline: TaskDeadline): boolean {
  if ('date' in deadline) return !task.dueAt && task.dueDate === deadline.date;
  return !!task.dueAt && new Date(task.dueAt).getTime() === new Date(deadline.at).getTime();
}
