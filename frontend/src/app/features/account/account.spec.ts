import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WritableSignal, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AccountComponent, PASSWORD_CHANGED_MESSAGE } from './account';
import { AuthService, User } from '../../core/services/auth.service';
import { AccountService } from '../../core/services/account.service';
import { testUser } from '../boards/test-boards';
import { lastToast, toasts } from '../../core/services/toast-testing';

/** «Mi cuenta» (docs/mi-cuenta-especificacion.md, criterios 2 a 6, 8, 14 y 15). */
describe('AccountComponent', () => {
  let user: WritableSignal<User | null>;
  const account = {
    updateDisplayName: vi.fn(),
    updatePreferences: vi.fn(),
    changePassword: vi.fn()
  };

  beforeEach(() => vi.clearAllMocks());

  async function create(current: User) {
    user = signal(current);
    await TestBed.configureTestingModule({
      imports: [AccountComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: user.asReadonly() } },
        { provide: AccountService, useValue: account }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(AccountComponent);
    fixture.detectChanges();
    return fixture;
  }

  function type(el: HTMLElement, selector: string, value: string): void {
    const input = el.querySelector(selector) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
  }

  function submit(el: HTMLElement, buttonText: string): void {
    const button = [...el.querySelectorAll<HTMLButtonElement>('button[type="submit"]')]
      .find(b => b.textContent!.includes(buttonText))!;
    button.click();
  }

  function error(status: number, code: string, message: string): HttpErrorResponse {
    return new HttpErrorResponse({ status, error: { code, message } });
  }

  // ------------------------------------------------------------------ nombre visible

  it('rellena el nombre actual, guarda el nuevo sin espacios sobrantes y lo confirma', async () => {
    account.updateDisplayName.mockImplementation((name: string) => {
      const saved = testUser('ana', false, { displayName: name });
      user.set(saved);
      return of(saved);
    });
    const fixture = await create(testUser('ana', false, { displayName: 'Ana' }));
    const el: HTMLElement = fixture.nativeElement;
    expect((el.querySelector('#display-name') as HTMLInputElement).value).toBe('Ana');

    type(el, '#display-name', '  Ana María ');
    submit(el, 'Guardar nombre');
    fixture.detectChanges();

    expect(account.updateDisplayName).toHaveBeenCalledWith('Ana María');
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Nombre guardado.' });
    expect((el.querySelector('#display-name') as HTMLInputElement).value).toBe('Ana María');
  });

  it('un nombre vacío, solo con espacios o de más de 100 caracteres no se envía', async () => {
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    for (const value of ['', '   ']) {
      type(el, '#display-name', value);
      submit(el, 'Guardar nombre');
      fixture.detectChanges();
      expect(el.querySelector('#display-name-error')!.textContent).toContain('El nombre es obligatorio.');
    }
    fixture.componentInstance.nameForm.controls.displayName.setValue('x'.repeat(101));
    submit(el, 'Guardar nombre');
    fixture.detectChanges();
    expect(el.querySelector('#display-name-error')!.textContent).toContain('Como mucho 100 caracteres.');
    expect(account.updateDisplayName).not.toHaveBeenCalled();
  });

  it('si el servidor rechaza el nombre lo dice y no da por guardado', async () => {
    account.updateDisplayName.mockReturnValue(throwError(() => error(400, 'VALIDATION_ERROR', 'Los datos no son validos.')));
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    type(el, '#display-name', 'Otro');
    submit(el, 'Guardar nombre');
    fixture.detectChanges();
    expect(toasts()).toEqual([expect.objectContaining({ kind: 'error', message: 'Los datos no son validos.' })]);
  });

  // ------------------------------------------------------------------ contraseña

  function fillPassword(el: HTMLElement, current: string, next: string, repeat: string): void {
    type(el, '#current-password', current);
    type(el, '#new-password', next);
    type(el, '#repeat-password', repeat);
  }

  it('cambia la contraseña con la actual y la nueva dos veces, vacía los campos y avisa de las otras sesiones', async () => {
    account.changePassword.mockReturnValue(of(undefined));
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;

    fillPassword(el, 'vieja-123', 'nueva-1234', 'nueva-1234');
    submit(el, 'Cambiar contraseña');
    fixture.detectChanges();

    expect(account.changePassword).toHaveBeenCalledWith('vieja-123', 'nueva-1234');
    expect(lastToast()).toMatchObject({ kind: 'success', message: PASSWORD_CHANGED_MESSAGE });
    expect((el.querySelector('#new-password') as HTMLInputElement).value).toBe('');
  });

  it('si las dos nuevas no coinciden no se envía y lo dice junto al campo', async () => {
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    fillPassword(el, 'vieja-123', 'nueva-1234', 'nueva-12345');
    submit(el, 'Cambiar contraseña');
    fixture.detectChanges();
    expect(el.querySelector('#repeat-password-error')!.textContent).toContain('Las dos contraseñas nuevas no coinciden.');
    expect(account.changePassword).not.toHaveBeenCalled();
  });

  it('una nueva de menos de 8 caracteres no se envía', async () => {
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    fillPassword(el, 'vieja-123', '1234567', '1234567');
    submit(el, 'Cambiar contraseña');
    fixture.detectChanges();
    expect(el.querySelector('#new-password-error')!.textContent).toContain('Al menos 8 caracteres.');
    expect(account.changePassword).not.toHaveBeenCalled();
  });

  it('con la contraseña actual mal lo dice junto a ese campo, conserva lo escrito y el aviso se va al corregirla', async () => {
    account.changePassword.mockReturnValue(throwError(() =>
      error(422, 'WRONG_CURRENT_PASSWORD', 'La contrasena actual no es correcta.')));
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    fillPassword(el, 'mal', 'nueva-1234', 'nueva-1234');
    submit(el, 'Cambiar contraseña');
    fixture.detectChanges();

    expect(el.querySelector('#current-password-error')!.textContent).toContain('La contraseña actual no es correcta.');
    expect(el.querySelector('#current-password')!.getAttribute('aria-invalid')).toBe('true');
    expect((el.querySelector('#new-password') as HTMLInputElement).value).toBe('nueva-1234');
    // Se dice junto al campo: ni aviso flotante de error ni de éxito.
    expect(toasts()).toEqual([]);

    type(el, '#current-password', 'buena-123');
    fixture.detectChanges();
    expect(el.querySelector('#current-password-error')).toBeNull();
  });

  it('el usuario oculto para el gestor de contraseñas tiene etiqueta y no lo recorren el tabulador ni el lector', async () => {
    const fixture = await create(testUser('ana'));
    const el: HTMLElement = fixture.nativeElement;
    const input = el.querySelector('#account-username') as HTMLInputElement;
    expect(input.value).toBe('ana');
    expect(input.getAttribute('autocomplete')).toBe('username');
    expect(input.tabIndex).toBe(-1);
    expect(el.querySelector('label[for="account-username"]')).not.toBeNull();
    expect(input.closest('[aria-hidden="true"]')?.classList).toContain('visually-hidden');
  });

  // ------------------------------------------------------------------ opciones de la interfaz

  it('la opción de flechas refleja la del usuario y se guarda al marcarla', async () => {
    account.updatePreferences.mockImplementation((prefs: { showMoveArrows: boolean }) =>
      of(testUser('ana', prefs.showMoveArrows)));
    const fixture = await create(testUser('ana', false));
    const el: HTMLElement = fixture.nativeElement;
    const checkbox = el.querySelector('#show-move-arrows') as HTMLInputElement;
    expect(checkbox.checked).toBe(false);
    expect(el.textContent).toContain('Mostrar flechas para mover tareas');

    checkbox.click();
    fixture.detectChanges();
    expect(account.updatePreferences).toHaveBeenCalledWith({ showMoveArrows: true });
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Las tarjetas mostrarán las flechas.' });

    checkbox.click();
    expect(account.updatePreferences).toHaveBeenLastCalledWith({ showMoveArrows: false });
  });

  it('si no se puede guardar la opción, la casilla vuelve a como estaba y lo dice', async () => {
    account.updatePreferences.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 0 })));
    const fixture = await create(testUser('ana', false));
    const el: HTMLElement = fixture.nativeElement;
    const checkbox = el.querySelector('#show-move-arrows') as HTMLInputElement;
    checkbox.click();
    fixture.detectChanges();
    expect(checkbox.checked).toBe(false);
    expect(lastToast()).toMatchObject({ kind: 'error' });
    expect(lastToast()!.message).toContain('No se puede conectar con el servidor');
  });

  // ------------------------------------------------------------------ ADMIN y correo

  it('el ADMIN ve nombre y contraseña pero no las opciones de la interfaz', async () => {
    const fixture = await create(testUser('admin', false, { role: 'ADMIN' }));
    const el: HTMLElement = fixture.nativeElement;
    expect(el.querySelector('#display-name')).not.toBeNull();
    expect(el.querySelector('#current-password')).not.toBeNull();
    expect(el.querySelector('#show-move-arrows')).toBeNull();
    expect(el.textContent).not.toContain('Opciones de la interfaz');
  });

  it('no muestra el correo', async () => {
    const fixture = await create(testUser('ana', false, { email: 'ana@empresa.test' } as Partial<User>));
    const text = (fixture.nativeElement as HTMLElement).textContent!;
    expect(text).not.toContain('ana@empresa.test');
    expect(text.toLowerCase()).not.toContain('correo');
  });
});
