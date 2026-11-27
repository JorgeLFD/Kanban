import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { UserListComponent } from './user-list';
import { UserAdminResponse, UserManagementService } from '../../../core/services/user-management.service';

function account(id: string, role: 'ADMIN' | 'USER'): UserAdminResponse {
  return {
    id, username: id, email: `${id}@test.com`, displayName: `Nombre ${id}`, role, active: true,
    invitationPending: false, createdAt: '', updatedAt: ''
  };
}

describe('UserListComponent (ADR-004: el rol no cambia)', () => {
  const updateUser = vi.fn();
  const createUser = vi.fn();

  async function create() {
    vi.clearAllMocks();
    updateUser.mockReturnValue(of(account('ana', 'USER')));
    createUser.mockReturnValue(of(account('nuevo', 'ADMIN')));
    const svc: Partial<UserManagementService> = {
      listAll: () => of([account('ana', 'USER'), account('root', 'ADMIN')]),
      updateUser,
      createUser,
      generateInvitationToken: () => of({ username: 'nuevo', token: 't', expiresAt: '' })
    };
    await TestBed.configureTestingModule({
      imports: [UserListComponent],
      providers: [provideRouter([]), { provide: UserManagementService, useValue: svc }]
    }).compileComponents();
    const fixture = TestBed.createComponent(UserListComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('al editar muestra el rol sin selector y no lo envía', async () => {
    const fixture = await create();
    fixture.componentInstance.openEdit(account('ana', 'USER'));
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;

    expect(el.querySelector('#admin-user-role')).toBeNull();
    expect(el.querySelector('#admin-user-role-fixed')?.textContent?.trim()).toBe('Usuario');

    fixture.componentInstance.form.patchValue({ displayName: 'Ana Nueva' });
    fixture.componentInstance.submit();

    expect(updateUser).toHaveBeenCalledWith('ana', { email: 'ana@test.com', displayName: 'Ana Nueva' });
  });

  it('al crear se puede elegir el rol', async () => {
    const fixture = await create();
    fixture.componentInstance.openCreate();
    fixture.detectChanges();
    const el: HTMLElement = fixture.nativeElement;

    expect(el.querySelector('#admin-user-role')).not.toBeNull();
    expect(el.querySelector('#admin-user-role-fixed')).toBeNull();

    fixture.componentInstance.form.patchValue({
      username: 'nuevo', email: 'nuevo@test.com', displayName: 'Nuevo', role: 'ADMIN'
    });
    fixture.componentInstance.submit();

    expect(createUser).toHaveBeenCalledWith(
      { username: 'nuevo', email: 'nuevo@test.com', displayName: 'Nuevo', role: 'ADMIN' });
  });

  it('tras editar, crear vuelve a ofrecer el selector de rol', async () => {
    const fixture = await create();
    fixture.componentInstance.openEdit(account('root', 'ADMIN'));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#admin-user-role-fixed')?.textContent?.trim()).toBe('Administrador');

    fixture.componentInstance.openCreate();
    fixture.detectChanges();
    expect(fixture.componentInstance.form.get('role')!.enabled).toBe(true);
    expect(fixture.nativeElement.querySelector('#admin-user-role')).not.toBeNull();
  });
});
