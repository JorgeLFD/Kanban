import { ColumnResponse, MoveTaskRequest, SwimlaneResponse, TaskResponse } from '../../core/services/board-api.service';

/** Fila del tablero: un swimlane o la zona «Sin asignar» (id null). */
export interface BoardRow {
  id: string | null;
  name: string;
}

export function groupKey(columnId: string, swimlaneId: string | null): string {
  return `${columnId}|${swimlaneId ?? ''}`;
}

/** Agrupa las tareas activas por (columna, swimlane), ordenadas por posicion. */
export function groupTasks(tasks: TaskResponse[]): Map<string, TaskResponse[]> {
  const groups = new Map<string, TaskResponse[]>();
  for (const task of tasks) {
    const key = groupKey(task.columnId, task.swimlaneId);
    const group = groups.get(key) ?? [];
    group.push(task);
    groups.set(key, group);
  }
  for (const group of groups.values()) group.sort((a, b) => (a.position ?? 0) - (b.position ?? 0));
  return groups;
}

/**
 * Especificacion §5.1: sin swimlanes, las tareas van directamente en sus columnas (una sola fila sin titulo).
 * Con swimlanes, «Sin asignar» solo aparece si contiene tareas, y siempre al final. Mientras se arrastra una
 * tarjeta ({@code dragging}) aparece siempre, para poder soltarla alli.
 */
export function boardRows(swimlanes: SwimlaneResponse[], tasks: TaskResponse[], dragging = false): BoardRow[] {
  if (swimlanes.length === 0) return [{ id: null, name: '' }];
  const rows: BoardRow[] = [...swimlanes]
    .sort((a, b) => a.position - b.position)
    .map(s => ({ id: s.id, name: s.name }));
  if (dragging || tasks.some(t => t.swimlaneId === null)) rows.push({ id: null, name: 'Sin asignar' });
  return rows;
}

export type MoveDirection = 'up' | 'down' | 'left' | 'right';

/**
 * Movimiento sin drag & drop. Arriba/abajo reordenan dentro del grupo; izquierda/derecha llevan la tarea al final
 * del mismo swimlane en la columna contigua. Devuelve null si el movimiento no tiene efecto.
 */
export function moveTarget(task: TaskResponse, direction: MoveDirection, columns: ColumnResponse[],
                           groups: Map<string, TaskResponse[]>): MoveTaskRequest | null {
  const group = groups.get(groupKey(task.columnId, task.swimlaneId)) ?? [];
  const index = group.findIndex(t => t.id === task.id);
  const base = { expectedVersion: task.version, swimlaneId: task.swimlaneId };
  if (direction === 'up' || direction === 'down') {
    const position = direction === 'up' ? index - 1 : index + 1;
    if (index < 0 || position < 0 || position >= group.length) return null;
    return { ...base, columnId: task.columnId, position };
  }
  const ordered = [...columns].sort((a, b) => a.position - b.position);
  const columnIndex = ordered.findIndex(c => c.id === task.columnId);
  const target = ordered[columnIndex + (direction === 'left' ? -1 : 1)];
  if (columnIndex < 0 || !target) return null;
  const destination = groups.get(groupKey(target.id, task.swimlaneId)) ?? [];
  return { ...base, columnId: target.id, position: destination.length };
}

/**
 * Destino de un arrastre: la tarea se suelta en el grupo (columna, swimlane) en el indice {@code index}, contado sin
 * la propia tarea, que es lo que espera el servidor. El indice se limita al tamaño del grupo. Devuelve null si la
 * tarea vuelve a su sitio.
 */
export function dropTarget(task: TaskResponse, columnId: string, swimlaneId: string | null, index: number,
                           groups: Map<string, TaskResponse[]>): MoveTaskRequest | null {
  const destination = (groups.get(groupKey(columnId, swimlaneId)) ?? []).filter(t => t.id !== task.id);
  const position = Math.max(0, Math.min(index, destination.length));
  const sameGroup = task.columnId === columnId && task.swimlaneId === swimlaneId;
  const current = (groups.get(groupKey(task.columnId, task.swimlaneId)) ?? []).findIndex(t => t.id === task.id);
  if (sameGroup && current === position) return null;
  return { expectedVersion: task.version, columnId, swimlaneId, position };
}

/**
 * Aplica en local un movimiento ya enviado al servidor, para que la tarjeta se quede donde se solto mientras llega la
 * respuesta; la recarga posterior trae el estado real. Renumera el grupo de origen y el de destino.
 */
export function applyMove(tasks: TaskResponse[], taskId: string, move: MoveTaskRequest): TaskResponse[] {
  const moved = tasks.find(t => t.id === taskId);
  if (!moved) return tasks;
  const groups = groupTasks(tasks.filter(t => t.id !== taskId));
  const key = groupKey(move.columnId, move.swimlaneId);
  const destination = groups.get(key) ?? [];
  destination.splice(move.position, 0, { ...moved, columnId: move.columnId, swimlaneId: move.swimlaneId });
  groups.set(key, destination);
  return [...groups.values()].flatMap(group => group.map((t, i) => t.position === i ? t : { ...t, position: i }));
}

/** Confirmacion de borrado con el recuento que el servidor comprobara (ADR-001 D4). */
export function deleteColumnQuestion(column: ColumnResponse): string {
  const n = column.totalTaskCount;
  const tasks = n === 0 ? 'No tiene tareas.'
    : n === 1 ? 'Se eliminara definitivamente su unica tarea, activa o archivada.'
    : `Se eliminaran definitivamente sus ${n} tareas, activas y archivadas.`;
  return `¿Eliminar la columna ${column.name}? ${tasks} No se podra deshacer.`;
}

export function deleteSwimlaneQuestion(swimlane: SwimlaneResponse): string {
  const n = swimlane.taskCount;
  const tasks = n === 0 ? 'No tiene tareas.'
    : n === 1 ? 'Su tarea pasara a «Sin asignar».'
    : `Sus ${n} tareas pasaran a «Sin asignar».`;
  return `¿Eliminar el swimlane ${swimlane.name}? ${tasks}`;
}
