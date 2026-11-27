import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type UserRole = 'ADMIN' | 'USER';

export interface UserAdminResponse {
  id: string;
  username: string;
  email: string;
  displayName: string;
  role: UserRole;
  active: boolean;
  invitationPending: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface CreateUserRequest {
  username: string;
  email: string;
  displayName: string;
  role: UserRole;
}

/** El rol no se edita: se elige al crear la cuenta y no cambia nunca (ADR-004). */
export interface UpdateUserRequest {
  email: string;
  displayName: string;
}

export interface InvitationTokenResponse {
  username: string;
  token: string;
  expiresAt: string;
}

@Injectable({ providedIn: 'root' })
export class UserManagementService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/users';

  listAll(): Observable<UserAdminResponse[]> {
    return this.http.get<UserAdminResponse[]>(this.base);
  }

  createUser(req: CreateUserRequest): Observable<UserAdminResponse> {
    return this.http.post<UserAdminResponse>(this.base, req);
  }

  updateUser(id: string, req: UpdateUserRequest): Observable<UserAdminResponse> {
    return this.http.put<UserAdminResponse>(`${this.base}/${id}`, req);
  }

  setActive(id: string, value: boolean): Observable<UserAdminResponse> {
    return this.http.put<UserAdminResponse>(`${this.base}/${id}/active`, null, {
      params: { value: String(value) }
    });
  }

  generateInvitationToken(id: string): Observable<InvitationTokenResponse> {
    return this.http.post<InvitationTokenResponse>(`${this.base}/${id}/invitation-token`, null);
  }
}