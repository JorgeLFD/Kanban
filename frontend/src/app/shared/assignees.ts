import type { AssigneeResponse } from '../core/services/board-api.service';

/** Especificación del Hito 3, §8: hasta 10 responsables por tarea (el servidor lo vuelve a comprobar). */
export const MAX_ASSIGNEES = 10;

/** En la tarjeta, hasta 3 círculos y, si hay más, «+N» (especificación §8). */
export const MAX_CARD_ASSIGNEES = 3;

/** Los círculos que se pintan en la tarjeta y los que quedan dentro del «+N». */
export interface CardAssignees {
  shown: AssigneeResponse[];
  hidden: AssigneeResponse[];
}

export function cardAssignees(assignees: readonly AssigneeResponse[]): CardAssignees {
  return { shown: assignees.slice(0, MAX_CARD_ASSIGNEES), hidden: assignees.slice(MAX_CARD_ASSIGNEES) };
}

/** Nombre de un responsable tal como se lee al pasar el ratón: «Luis», o «Carlos (desactivado)». */
export function assigneeName(assignee: AssigneeResponse): string {
  return assignee.active ? assignee.displayName : `${assignee.displayName} (desactivado)`;
}

const LIST = new Intl.ListFormat('es', { style: 'long', type: 'conjunction' });

/** Nombres seguidos en español: «Ana», «Ana y Luis», «Ana, Luis y Carlos (desactivado)». */
export function assigneeNames(assignees: readonly AssigneeResponse[]): string {
  return LIST.format(assignees.map(assigneeName));
}

/** Para los lectores de pantalla, con todos los nombres aunque la tarjeta pinte solo 3: «Responsables: Ana y Luis». */
export function assigneesLabel(assignees: readonly AssigneeResponse[]): string {
  return `${assignees.length === 1 ? 'Responsable' : 'Responsables'}: ${assigneeNames(assignees)}`;
}
