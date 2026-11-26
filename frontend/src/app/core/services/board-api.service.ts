import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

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
  readOnly: boolean;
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
}

export interface SwimlaneResponse {
  id: string;
  boardId: string;
  name: string;
  position: number;
  version: number;
  readOnly: boolean;
}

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
  version: number;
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

  listColumns(boardId: string, archived = false): Observable<ColumnResponse[]> {
    return this.http.get<ColumnResponse[]>(`${this.base}/${boardId}/columns`,
      archived ? { params: { archived: 'true' } } : {});
  }

  createColumn(boardId: string, name: string): Observable<ColumnResponse> {
    return this.http.post<ColumnResponse>(`${this.base}/${boardId}/columns`, { name });
  }

  updateColumn(boardId: string, column: ColumnResponse, name: string): Observable<ColumnResponse> {
    return this.http.put<ColumnResponse>(`${this.base}/${boardId}/columns/${column.id}`, {
      name,
      expectedVersion: column.version
    });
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

  listSwimlanes(boardId: string): Observable<SwimlaneResponse[]> {
    return this.http.get<SwimlaneResponse[]>(`${this.base}/${boardId}/swimlanes`);
  }

  createSwimlane(boardId: string, name: string): Observable<SwimlaneResponse> {
    return this.http.post<SwimlaneResponse>(`${this.base}/${boardId}/swimlanes`, { name });
  }

  updateSwimlane(boardId: string, swimlane: SwimlaneResponse, name: string): Observable<SwimlaneResponse> {
    return this.http.put<SwimlaneResponse>(`${this.base}/${boardId}/swimlanes/${swimlane.id}`, {
      name,
      expectedVersion: swimlane.version
    });
  }

  listTasks(boardId: string): Observable<TaskResponse[]> {
    return this.http.get<TaskResponse[]>(`${this.base}/${boardId}/tasks`);
  }

  createTask(boardId: string, req: CreateTaskRequest): Observable<TaskMutationResponse> {
    return this.http.post<TaskMutationResponse>(`${this.base}/${boardId}/tasks`, req);
  }

  updateTask(boardId: string, task: TaskResponse, code: string, title: string): Observable<TaskMutationResponse> {
    return this.http.patch<TaskMutationResponse>(`${this.base}/${boardId}/tasks/${task.id}`,
      { expectedVersion: task.version, code, title });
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
