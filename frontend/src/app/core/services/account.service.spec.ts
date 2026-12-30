import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { AccountService } from './account.service';
import { AuthService } from './auth.service';
import { testUser } from '../../features/boards/test-boards';

/** Llamadas de «Mi cuenta»: el usuario que devuelve el servidor pasa a la sesión y se ve al momento (criterios 5 y 8). */
describe('AccountService', () => {
  let service: AccountService;
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])]
    });
    service = TestBed.inject(AccountService);
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('guardar el nombre envía solo el nombre y pone el usuario nuevo en la sesión', () => {
    service.updateDisplayName('Ana María').subscribe();
    const req = http.expectOne('/api/users/me');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ displayName: 'Ana María' });
    req.flush(testUser('ana', false, { displayName: 'Ana María' }));
    expect(auth.user()?.displayName).toBe('Ana María');
  });

  it('guardar las opciones pone el usuario nuevo en la sesión', () => {
    service.updatePreferences({ showMoveArrows: true }).subscribe();
    const req = http.expectOne('/api/users/me/preferences');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ showMoveArrows: true });
    req.flush(testUser('ana', true));
    expect(auth.user()?.preferences.showMoveArrows).toBe(true);
  });

  it('si falla, la sesión no cambia', () => {
    auth.updateUser(testUser('ana', false, { displayName: 'Ana' }));
    service.updatePreferences({ showMoveArrows: true }).subscribe({ error: () => undefined });
    http.expectOne('/api/users/me/preferences').flush({ code: 'VALIDATION_ERROR' }, { status: 400, statusText: 'Bad Request' });
    expect(auth.user()?.preferences.showMoveArrows).toBe(false);
  });

  it('cambiar la contraseña envía la actual y la nueva', () => {
    service.changePassword('vieja-123', 'nueva-1234').subscribe();
    const req = http.expectOne('/api/users/me/password');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ currentPassword: 'vieja-123', newPassword: 'nueva-1234' });
    req.flush(null, { status: 204, statusText: 'No Content' });
  });
});
