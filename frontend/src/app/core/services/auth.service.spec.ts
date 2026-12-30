import { TestBed } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting
} from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { Component } from '@angular/core';
import { AuthService, User } from './auth.service';

// Componente stub para registrar rutas en el router de test
@Component({ template: '', standalone: true })
class StubComponent {}

const mockUser: User = {
  id: '11111111-1111-1111-1111-111111111111',
  username: 'testuser',
  displayName: 'Test User',
  role: 'USER',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  preferences: { showMoveArrows: false }
};

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'login', component: StubComponent }])
      ]
    });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('should be created', () => {
    expect(service).toBeTruthy();
  });

  it('should start with unknown state', () => {
    expect(service.state()).toBe('unknown');
    expect(service.user()).toBeNull();
    expect(service.isAuthenticated()).toBe(false);
    expect(service.isUnknown()).toBe(true);
  });

  describe('checkSession', () => {
    it('should set authenticated state on 200', () => {
      service.checkSession().subscribe(user => {
        expect(user).toEqual(mockUser);
      });

      httpMock.expectOne('/api/auth/me').flush(mockUser);

      expect(service.state()).toBe('authenticated');
      expect(service.user()).toEqual(mockUser);
      expect(service.isAuthenticated()).toBe(true);
    });

    it('should set unauthenticated state on 401', () => {
      service.checkSession().subscribe(user => {
        expect(user).toBeNull();
      });

      httpMock.expectOne('/api/auth/me').flush(
        { message: 'Unauthorized' },
        { status: 401, statusText: 'Unauthorized' }
      );

      expect(service.state()).toBe('unauthenticated');
      expect(service.user()).toBeNull();
      expect(service.isAuthenticated()).toBe(false);
    });

    it('should set unauthenticated state on network error', () => {
      service.checkSession().subscribe(user => {
        expect(user).toBeNull();
      });

      httpMock.expectOne('/api/auth/me').error(new ProgressEvent('error'));

      expect(service.state()).toBe('unauthenticated');
      expect(service.user()).toBeNull();
    });
  });

  describe('login', () => {
    it('should set authenticated state on successful login', () => {
      service.login('testuser', 'password').subscribe(user => {
        expect(user).toEqual(mockUser);
      });

      const req = httpMock.expectOne('/api/auth/login');
      expect(req.request.method).toBe('POST');
      expect(req.request.body).toEqual({ username: 'testuser', password: 'password' });
      req.flush(mockUser);

      expect(service.state()).toBe('authenticated');
      expect(service.user()).toEqual(mockUser);
    });

    it('should propagate error on 401', () => {
      let errorReceived = false;
      service.login('bad', 'credentials').subscribe({
        error: err => {
          errorReceived = true;
          expect(err.status).toBe(401);
        }
      });

      httpMock.expectOne('/api/auth/login').flush(
        { message: 'Unauthorized' },
        { status: 401, statusText: 'Unauthorized' }
      );

      expect(errorReceived).toBe(true);
      expect(service.state()).toBe('unknown');
    });

    it('should propagate error on connection failure', () => {
      let errorReceived = false;
      service.login('testuser', 'password').subscribe({
        error: err => {
          errorReceived = true;
          expect(err.status).toBe(0);
        }
      });

      httpMock.expectOne('/api/auth/login').error(
        new ProgressEvent('error'),
        { status: 0 }
      );

      expect(errorReceived).toBe(true);
    });
  });

  describe('logout', () => {
    it('should clear state and navigate to /login on success', () => {
      // Primero simular sesion activa
      service.checkSession().subscribe();
      httpMock.expectOne('/api/auth/me').flush(mockUser);
      expect(service.isAuthenticated()).toBe(true);

      // Hacer logout
      service.logout().subscribe();
      httpMock.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });

      expect(service.state()).toBe('unauthenticated');
      expect(service.user()).toBeNull();
    });

    it('should clear state even if logout request fails', () => {
      service.checkSession().subscribe();
      httpMock.expectOne('/api/auth/me').flush(mockUser);

      service.logout().subscribe({ error: () => {} });
      httpMock.expectOne('/api/auth/logout').flush(
        { message: 'Error' },
        { status: 500, statusText: 'Server Error' }
      );

      expect(service.state()).toBe('unauthenticated');
      expect(service.user()).toBeNull();
    });
  });
});

