import { TestBed } from '@angular/core/testing';
import {
  HttpTestingController,
  provideHttpClientTesting
} from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { AuthService, User } from './services/auth.service';
import { sessionInitializer } from './app.initializer';

const mockUser: User = {
  id: '11111111-1111-1111-1111-111111111111',
  username: 'testuser',
  displayName: 'Test User',
  role: 'USER',
  active: true,
  createdAt: '2026-01-01T00:00:00Z',
  preferences: { showMoveArrows: false }
};

describe('sessionInitializer', () => {
  let authService: AuthService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting()
      ]
    });
    authService = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('waits for a valid session before resolving', async () => {
    const initialization = TestBed.runInInjectionContext(sessionInitializer);
    let settled = false;
    initialization.then(() => settled = true);

    await Promise.resolve();
    expect(settled).toBe(false);

    httpMock.expectOne('/api/auth/me').flush(mockUser);
    await initialization;

    expect(authService.state()).toBe('authenticated');
    expect(authService.user()).toEqual(mockUser);
  });

  it('resolves with an unauthenticated state for a 401 response', async () => {
    const initialization = TestBed.runInInjectionContext(sessionInitializer);

    httpMock.expectOne('/api/auth/me').flush(
      { message: 'Unauthorized' },
      { status: 401, statusText: 'Unauthorized' }
    );
    await initialization;

    expect(authService.state()).toBe('unauthenticated');
    expect(authService.user()).toBeNull();
  });

  it('resolves with an unauthenticated state when the request fails', async () => {
    const initialization = TestBed.runInInjectionContext(sessionInitializer);

    httpMock.expectOne('/api/auth/me').error(new ProgressEvent('error'));
    await initialization;

    expect(authService.state()).toBe('unauthenticated');
    expect(authService.user()).toBeNull();
  });
});