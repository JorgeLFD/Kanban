import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import type { AccessType, BoardPermission, MemberProfile } from '../../features/boards/board-permissions';

export type WipMode = 'FLEXIBLE' | 'STRICT';

export interface BoardResponse {
  id: string;
  name: string;
  description: string | null;
  ownerId: string;
  ownerDisplayName: string | null;
  createdAt: string;
  updatedAt: string;
  archivedAt: string | null;
  version: number;
  /** Todos los miembros, activos o no. */
  memberCount: number;
  /** Tipo de acceso de quien pide (diseno 2b §6.1). */
  accessType: AccessType;
  /** Permisos guardados de quien pide, en el orden del catalogo; vacio para el ADMIN. */
  permissions: BoardPermission[];
  /** Solo para el administrador de la plataforma. */
  readOnly: boolean;
}

/** Miembro de un tablero (diseno 2b §4). Nunca lleva el correo. */
export interface MemberResponse {
  userId: string;
  username: string;
  displayName: string;
  active: boolean;
  owner: boolean;
  permissions: BoardPermission[];
  profile: MemberProfile;
  /** Version de su fila: para cambiar sus permisos o retirarlo. */
  version: number;
  joinedAt: string;
}

/** Plantilla fija de permisos (diseno 2b §4.2). */
export interface BoardProfileResponse {
  code: 'READER' | 'BASIC' | 'COLLABORATOR';
  permissions: BoardPermission[];
}

export interface MemberCandidateResponse {
  userId: string;
  username: string;
  displayName: string;
}

export interface BoardListResponse {
  active: BoardResponse[];
  archived: BoardResponse[];
}

export interface ColumnResponse {
  id: string;
  boardId: string;
  name: string;
  position: number;
  wipLimit: number | null;
  wipMode: WipMode;
  archivedAt: string | null;
  version: number;
  activeTaskCount: number;
  wipExceeded: boolean;
  readOnly: boolean;
  /** Solo en la respuesta de una escritura: 'WIP_LIMIT_EXCEEDED' si la columna queda por encima de su limite. */
  warning: string | null;
  /** Tareas activas y archivadas de la columna: el recuento que confirma su eliminacion (ADR-001 D4). */
  totalTaskCount: number;
}

export interface SwimlaneResponse {
  id: string;
  boardId: string;
  name: string;
  position: number;
  version: number;
  readOnly: boolean;
  /** Tareas activas y archivadas que pasaran a «Sin asignar» si se elimina (ADR-001 D4). */
  taskCount: number;
}

/** Paleta fija de colores de una tarea (Hito 3 §5). Sin color es null. */
export type TaskColor = 'RED' | 'ORANGE' | 'YELLOW' | 'GREEN' | 'TEAL' | 'BLUE' | 'PURPLE' | 'PINK';

/** Prioridad de una tarea (Hito 3 §6): obligatoria, «media» por defecto. */
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

/** Fecha limite elegida (Hito 3 §7): un dia sin hora ({@code date}, «2027-03-15») o un instante con hora ({@code at}). */
export type TaskDeadline = { date: string } | { at: string };

export interface TaskResponse {
  id: string;
  boardId: string;
  columnId: string;
  swimlaneId: string | null;
  code: string;
  title: string;
  position: number | null;
  archived: boolean;
  archivedAt: string | null;
  archiveOrigin: 'INDIVIDUAL' | 'COLUMN' | null;
  createdAt: string;
  updatedAt: string;
  /** Version del sitio de la tarea: columna, swimlane, orden y archivado (Hito 3 §3). */
  version: number;
  /** Version de codigo y titulo. */
  titleVersion: number;
  /** Version de la descripcion. */
  descriptionVersion: number;
  color: TaskColor | null;
  priority: TaskPriority;
  /** Fecha limite sin hora («2027-03-15»): vence al terminar ese dia en la hora de quien mira. */
  dueDate: string | null;
  /** Fecha limite con hora: un instante (ISO, en UTC). Nunca va con {@code dueDate}. */
  dueAt: string | null;
  dueNote: string | null;
  /** Version de la fecha limite: fecha, hora y nota. */
  deadlineVersion: number;
  /** Numero de comentarios (Hito 3, unidad 3-4): la tarjeta lo muestra si hay alguno. */
  commentCount: number;
  /** Responsables (Hito 3, unidad 3-3), por orden de asignacion. */
  assignees: AssigneeResponse[];
}

/** Responsable de una tarea (Hito 3 §8; diseno §2.5). Nunca lleva el correo. */
export interface AssigneeResponse {
  userId: string;
  displayName: string;
  /** La cuenta sigue activa; si no, sigue en sus tareas y se marca como «desactivado». */
  active: boolean;
}

/** Una tarea con su descripcion (Hito 3 §2.5): la lectura de una tarea y las escrituras de sus datos. */
export interface TaskDetailResponse extends TaskResponse {
  /** HTML ya limpio por el servidor, o null sin descripcion. */
  description: string | null;
}

/** Comentario de una tarea (Hito 3 §9; diseno §5). Texto sencillo: se pinta siempre como texto, nunca como HTML. */
export interface CommentResponse {
  id: string;
  authorId: string;
  authorName: string;
  /** El autor sigue con la cuenta activa; si no, se marca como «desactivado». */
  authorActive: boolean;
  body: string;
  createdAt: string;
  /** Ultima edicion, o null si no se ha editado nunca. */
  editedAt: string | null;
  version: number;
  /** Lo escribio quien mira: puede editarlo y borrarlo (el servidor lo vuelve a comprobar). */
  mine: boolean;
}

/** Respuesta de las escrituras de tareas: la tarea y, separado, el contexto de la operacion. */
export interface TaskMutationResponse {
  task: TaskResponse;
  /** locationChanged: se restauro en otra columna (alternativeColumnId) porque la original esta archivada. */
  operation: { wipWarning: boolean; locationChanged: boolean; alternativeColumnId: string | null };
}

export interface CreateTaskRequest {
  columnId: string;
  swimlaneId: string | null;
  code: string;
  title: string;
}

export interface MoveTaskRequest {
  expectedVersion: number;
  columnId: string;
  swimlaneId: string | null;
  /** Indice en el grupo destino despues de retirar la tarea de su grupo de origen. */
  position: number;
}

@Injectable({ providedIn: 'root' })
export class BoardApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/boards';

  listBoards(): Observable<BoardListResponse> {
    return this.http.get<BoardListResponse>(this.base);
  }

  createBoard(name: string): Observable<BoardResponse> {
    return this.http.post<BoardResponse>(this.base, { name, description: null });
  }

  getBoard(boardId: string): Observable<BoardResponse> {
    return this.http.get<BoardResponse>(`${this.base}/${boardId}`);
  }

  updateBoard(board: BoardResponse, name: string): Observable<BoardResponse> {
    return this.http.put<BoardResponse>(`${this.base}/${board.id}`,
      { name, description: board.description, expectedVersion: board.version });
  }

  archiveBoard(board: BoardResponse): Observable<BoardResponse> {
    return this.http.post<BoardResponse>(`${this.base}/${board.id}/archive`, null,
      { params: { expectedVersion: String(board.version) } });
  }

  restoreBoard(board: BoardResponse): Observable<BoardResponse> {
    return this.http.post<BoardResponse>(`${this.base}/${board.id}/restore`, null,
      { params: { expectedVersion: String(board.version) } });
  }

  // ------------------------------------------------------------------ miembros (diseno 2b §4)

  listMembers(boardId: string): Observable<MemberResponse[]> {
    return this.http.get<MemberResponse[]>(`${this.base}/${boardId}/members`);
  }

  listProfiles(): Observable<BoardProfileResponse[]> {
    return this.http.get<BoardProfileResponse[]>('/api/board-profiles');
  }

  /** Usuarios activos que se pueden anadir: al menos 2 caracteres, como mucho 10 resultados. */
  searchMemberCandidates(boardId: string, query: string): Observable<MemberCandidateResponse[]> {
    return this.http.get<MemberCandidateResponse[]>(`${this.base}/${boardId}/member-candidates`,
      { params: { q: query.trim() } });
  }

  addMember(boardId: string, userId: string, permissions: BoardPermission[]): Observable<MemberResponse> {
    return this.http.post<MemberResponse>(`${this.base}/${boardId}/members`, { userId, permissions });
  }

  updateMemberPermissions(boardId: string, member: MemberResponse, permissions: BoardPermission[]): Observable<MemberResponse> {
    return this.http.put<MemberResponse>(`${this.base}/${boardId}/members/${member.userId}/permissions`,
      { permissions, expectedVersion: member.version });
  }

  removeMember(boardId: string, member: MemberResponse): Observable<void> {
    return this.http.delete<void>(`${this.base}/${boardId}/members/${member.userId}`,
      { params: { expectedVersion: String(member.version) } });
  }

  leaveBoard(boardId: string): Observable<void> {
    return this.http.post<void>(`${this.base}/${boardId}/leave`, null);
  }

  /** Con la version del tablero, que guarda al propietario. Devuelve el tablero visto por quien llama. */
  transferOwnership(board: BoardResponse, newOwnerId: string): Observable<BoardResponse> {
    return this.http.post<BoardResponse>(`${this.base}/${board.id}/transfer-ownership`,
      { newOwnerId, expectedVersion: board.version });
  }

  // ------------------------------------------------------------------ columnas

  listColumns(boardId: string, archived = false): Observable<ColumnResponse[]> {
    return this.http.get<ColumnResponse[]>(`${this.base}/${boardId}/columns`,
      archived ? { params: { archived: 'true' } } : {});
  }

  /** Crea una columna en el hueco {@code position} (0 = la primera); sin posicion, al final. El servidor la limita al final. */
  createColumn(boardId: string, name: string, position?: number): Observable<ColumnResponse> {
    return this.http.post<ColumnResponse>(`${this.base}/${boardId}/columns`, { name, position });
  }

  updateColumn(boardId: string, column: ColumnResponse, name: string): Observable<ColumnResponse> {
    return this.http.put<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}`, {
      name,
      expectedVersion: column.version
    });
  }

  /** Mueve la columna a {@code position} entre las activas (el servidor la limita al final). */
  reorderColumn(boardId: string, column: ColumnResponse, position: number): Observable<ColumnResponse> {
    return this.http.put<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}/position`,
      { position, expectedVersion: column.version });
  }

  configureColumnWip(boardId: string, column: ColumnResponse, limit: number | null, mode: WipMode): Observable<ColumnResponse> {
    return this.http.put<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}/wip`, {
      limit,
      mode,
      expectedVersion: column.version
    });
  }

  archiveColumn(boardId: string, column: ColumnResponse): Observable<ColumnResponse> {
    return this.http.post<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}/archive`, null,
      { params: { expectedVersion: String(column.version) } });
  }

  restoreColumn(boardId: string, column: ColumnResponse): Observable<ColumnResponse> {
    return this.http.post<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}/restore`, null,
      { params: { expectedVersion: String(column.version) } });
  }

  /** Elimina la columna y todas sus tareas. El servidor rechaza con 409 si el recuento confirmado ya no coincide. */
  deleteColumn(boardId: string, column: ColumnResponse): Observable<void> {
    return this.http.delete<void>(`${this.base}/${boardId}/columns/${column.id}`,
      { params: { expectedTaskCount: String(column.totalTaskCount) } });
  }

  listSwimlanes(boardId: string): Observable<SwimlaneResponse[]> {
    return this.http.get<SwimlaneResponse[]>(`${this.base}/${boardId}/swimlanes`);
  }

  /** Crea un swimlane en el hueco {@code position} (0 = el primero); sin posicion, al final. El servidor lo limita al final. */
  createSwimlane(boardId: string, name: string, position?: number): Observable<SwimlaneResponse> {
    return this.http.post<SwimlaneResponse>(`${this.base}/${boardId}/swimlanes`, { name, position });
  }

  updateSwimlane(boardId: string, swimlane: SwimlaneResponse, name: string): Observable<SwimlaneResponse> {
    return this.http.put<SwimlaneResponse>(`${this.base}/${boardId}/swimlanes/${swimlane.id}`, {
      name,
      expectedVersion: swimlane.version
    });
  }

  reorderSwimlane(boardId: string, swimlane: SwimlaneResponse, position: number): Observable<SwimlaneResponse> {
    return this.http.put<SwimlaneResponse>(`${this.base}/${boardId}/swimlanes/${swimlane.id}/position`,
      { position, expectedVersion: swimlane.version });
  }

  /** Elimina el swimlane; sus tareas pasan a «Sin asignar». 409 si el recuento confirmado ya no coincide. */
  deleteSwimlane(boardId: string, swimlane: SwimlaneResponse): Observable<void> {
    return this.http.delete<void>(`${this.base}/${boardId}/swimlanes/${swimlane.id}`,
      { params: { expectedTaskCount: String(swimlane.taskCount) } });
  }

  listTasks(boardId: string): Observable<TaskResponse[]> {
    return this.http.get<TaskResponse[]>(`${this.base}/${boardId}/tasks`);
  }

  /** Una tarea activa, con sus versiones vigentes y su descripcion. 404 TASK_NOT_FOUND si ya no existe o esta archivada. */
  getTask(boardId: string, taskId: string): Observable<TaskDetailResponse> {
    return this.http.get<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}`);
  }

  /** Una tarea archivada, con su descripcion (la ficha de solo lectura del Archivo). */
  getArchivedTask(boardId: string, taskId: string): Observable<TaskDetailResponse> {
    return this.http.get<TaskDetailResponse>(`${this.base}/${boardId}/tasks/archived/${taskId}`);
  }

  createTask(boardId: string, req: CreateTaskRequest): Observable<TaskMutationResponse> {
    return this.http.post<TaskMutationResponse>(`${this.base}/${boardId}/tasks`, req);
  }

  /** Codigo y titulo, con la version de codigo y titulo que se estaba editando ({@code titleVersion}). */
  updateTask(boardId: string, taskId: string, expectedVersion: number, code: string, title: string): Observable<TaskMutationResponse> {
    return this.http.patch<TaskMutationResponse>(`${this.base}/${boardId}/tasks/${taskId}`, { expectedVersion, code, title });
  }

  /** La descripcion entera (HTML), con la version de la descripcion que se estaba editando. Vacia la quita. */
  updateTaskDescription(boardId: string, taskId: string, expectedVersion: number, description: string): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/description`, { expectedVersion, description });
  }

  /** Se guarda al elegir, sin version (Hito 3 §3.1). null = sin color. */
  updateTaskColor(boardId: string, taskId: string, color: TaskColor | null): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/color`, { color });
  }

  /** Se guarda al elegir, sin version (Hito 3 §3.1). */
  updateTaskPriority(boardId: string, taskId: string, priority: TaskPriority): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/priority`, { priority });
  }

  /** Fecha (con o sin hora), al elegirla y sin version. Conserva la nota. */
  updateTaskDeadline(boardId: string, taskId: string, deadline: TaskDeadline): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/deadline`, deadline);
  }

  /** Quita la fecha, la hora y la nota. */
  clearTaskDeadline(boardId: string, taskId: string): Observable<TaskDetailResponse> {
    return this.http.delete<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/deadline`);
  }

  /** La nota, con la version de la fecha limite que se estaba editando. Vacia la quita. */
  updateTaskDueNote(boardId: string, taskId: string, expectedVersion: number, note: string): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/deadline/note`, { expectedVersion, note });
  }

  /** Asigna a un miembro del tablero (Hito 3 §8): sin version; repetirlo no cambia nada. */
  assignTask(boardId: string, taskId: string, userId: string): Observable<TaskDetailResponse> {
    return this.http.put<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/assignees/${userId}`, null);
  }

  /** Quita a un responsable; quitar a quien no esta no es un error. */
  unassignTask(boardId: string, taskId: string, userId: string): Observable<TaskDetailResponse> {
    return this.http.delete<TaskDetailResponse>(`${this.base}/${boardId}/tasks/${taskId}/assignees/${userId}`);
  }

  // ------------------------------------------------------------------ comentarios (Hito 3 §9; diseno §5)

  /** El mas reciente primero. Tambien de una tarea archivada. */
  listComments(boardId: string, taskId: string): Observable<CommentResponse[]> {
    return this.http.get<CommentResponse[]>(`${this.base}/${boardId}/tasks/${taskId}/comments`);
  }

  createComment(boardId: string, taskId: string, body: string): Observable<CommentResponse> {
    return this.http.post<CommentResponse>(`${this.base}/${boardId}/tasks/${taskId}/comments`, { body });
  }

  /** Solo el autor, con la version del comentario que se estaba editando. */
  updateComment(boardId: string, taskId: string, comment: CommentResponse, body: string): Observable<CommentResponse> {
    return this.http.put<CommentResponse>(`${this.base}/${boardId}/tasks/${taskId}/comments/${comment.id}`,
      { expectedVersion: comment.version, body });
  }

  deleteComment(boardId: string, taskId: string, comment: CommentResponse): Observable<void> {
    return this.http.delete<void>(`${this.base}/${boardId}/tasks/${taskId}/comments/${comment.id}`,
      { params: { expectedVersion: String(comment.version) } });
  }

  moveTask(boardId: string, taskId: string, req: MoveTaskRequest): Observable<TaskMutationResponse> {
    return this.http.post<TaskMutationResponse>(`${this.base}/${boardId}/tasks/${taskId}/move`, req);
  }

  archiveTask(boardId: string, task: TaskResponse): Observable<TaskMutationResponse> {
    return this.http.post<TaskMutationResponse>(`${this.base}/${boardId}/tasks/${task.id}/archive`, null,
      { params: { expectedVersion: String(task.version) } });
  }

  listArchivedTasks(boardId: string, query: string): Observable<TaskResponse[]> {
    const q = query.trim();
    return this.http.get<TaskResponse[]>(`${this.base}/${boardId}/tasks/archived`, q ? { params: { q } } : {});
  }

  restoreTask(boardId: string, task: TaskResponse): Observable<TaskMutationResponse> {
    return this.http.post<TaskMutationResponse>(`${this.base}/${boardId}/tasks/${task.id}/restore`, null,
      { params: { expectedVersion: String(task.version) } });
  }

  deleteTask(boardId: string, task: TaskResponse): Observable<void> {
    return this.http.delete<void>(`${this.base}/${boardId}/tasks/${task.id}`,
      { params: { expectedVersion: String(task.version) } });
  }
}
