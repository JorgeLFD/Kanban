import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { BoardMembersComponent } from './board-members';
import { AuthService } from '../../core/services/auth.service';
import { BoardApiService, BoardProfileResponse, BoardResponse, MemberResponse } from '../../core/services/board-api.service';
import { ALL_PERMISSIONS, BoardPermission } from './board-permissions';
import { memberView, testBoard } from './test-boards';
import { lastToast } from '../../core/services/toast-testing';

/** Dialogo de miembros (especificacion 2b §6 y §7; diseno §6.2 y §7, criterio 13). */

const PROFILES: BoardProfileResponse[] = [
  { code: 'READER', permissions: [] },
  { code: 'BASIC', permissions: ['TASK_EDIT', 'TASK_MOVE'] },
  { code: 'COLLABORATOR', permissions: ['TASK_EDIT', 'TASK_MOVE', 'TASK_ARCHIVE', 'TASK_DELETE', 'COLUMN_MANAGE', 'SWIMLANE_MANAGE'] }
];

function member(userId: string, displayName: string, permissions: BoardPermission[], extra: Partial<MemberResponse> = {}): MemberResponse {
  return {
    userId, username: displayName.toLowerCase(), displayName, active: true, owner: false, permissions,
    profile: 'CUSTOM', version: 4, joinedAt: '', ...extra
  };
}

const OWNER = member('owner', 'Ana', [...ALL_PERMISSIONS], { owner: true, profile: 'OWNER' });
const ME = member('u2', 'Yo', ['MEMBERS_MANAGE', 'PERMISSIONS_MANAGE']);
const BEA = member('u3', 'Bea', ['TASK_EDIT', 'TASK_MOVE'], { profile: 'BASIC' });

describe('BoardMembersComponent', () => {
  let board: BoardResponse;
  let userId: string;
  const api = {
    listMembers: vi.fn(),
    listProfiles: vi.fn(),
    searchMemberCandidates: vi.fn(),
    addMember: vi.fn(),
    updateMemberPermissions: vi.fn(),
    removeMember: vi.fn(),
    transferOwnership: vi.fn()
  };

  beforeEach(() => {
    vi.clearAllMocks();
    board = memberView('CUSTOM', ['MEMBERS_MANAGE', 'PERMISSIONS_MANAGE'], { memberCount: 3 });
    userId = 'u2';
    api.listMembers.mockReturnValue(of([OWNER, ME, BEA]));
    api.listProfiles.mockReturnValue(of(PROFILES));
  });

  async function create() {
    await TestBed.configureTestingModule({
      imports: [BoardMembersComponent],
      providers: [
        { provide: BoardApiService, useValue: api },
        { provide: AuthService, useValue: { user: signal({ id: userId }).asReadonly() } }
      ]
    }).compileComponents();
    const fixture = TestBed.createComponent(BoardMembersComponent);
    fixture.componentRef.setInput('board', board);
    fixture.detectChanges();
    return fixture;
  }

  function button(fixture: { nativeElement: HTMLElement }, label: string): HTMLButtonElement | null {
    return fixture.nativeElement.querySelector(`[aria-label="${label}"]`);
  }

  it('lista los miembros con su perfil; la fila propia y la del propietario no se pueden tocar', async () => {
    const fixture = await create();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Ana');
    expect(text).toContain('Propietario');
    expect(text).toContain('Básico');
    expect(text).toContain('(tú)');
    expect(button(fixture, 'Cambiar permisos de Bea')).not.toBeNull();
    expect(button(fixture, 'Retirar a Bea')).not.toBeNull();
    expect(button(fixture, 'Cambiar permisos de Ana')).toBeNull();
    expect(button(fixture, 'Retirar a Ana')).toBeNull();
    expect(button(fixture, 'Cambiar permisos de Yo')).toBeNull();
    expect(button(fixture, 'Retirar a Yo')).toBeNull();
    // Solo el propietario pasa la propiedad.
    expect(button(fixture, 'Pasar la propiedad a Bea')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Salir del tablero');
  });

  it('un Lector ve la lista, sin gestion', async () => {
    board = memberView('READER', []);
    const fixture = await create();
    expect(fixture.nativeElement.textContent).toContain('Bea');
    expect(button(fixture, 'Cambiar permisos de Bea')).toBeNull();
    expect(button(fixture, 'Retirar a Bea')).toBeNull();
    expect(fixture.nativeElement.querySelector('#member-search')).toBeNull();
  });

  it('el ADMIN de la plataforma ve la lista sin gestionar nada ni poder salir (criterio 10)', async () => {
    board = testBoard({ accessType: 'ADMIN', permissions: [], readOnly: true, memberCount: 3 });
    userId = 'admin';
    const fixture = await create();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Bea');
    for (const name of ['Ana', 'Yo', 'Bea']) {
      expect(button(fixture, `Cambiar permisos de ${name}`)).toBeNull();
      expect(button(fixture, `Retirar a ${name}`)).toBeNull();
      expect(button(fixture, `Pasar la propiedad a ${name}`)).toBeNull();
    }
    expect(fixture.nativeElement.querySelector('#member-search')).toBeNull();
    expect(text).not.toContain('Salir del tablero');
  });

  it('en un tablero archivado nadie gestiona miembros, pero un miembro puede salir (criterio 11, PO-3)', async () => {
    board = memberView('CUSTOM', [...ALL_PERMISSIONS], { archivedAt: '2026-11-27T00:00:00Z', memberCount: 3 });
    const fixture = await create();
    expect(button(fixture, 'Cambiar permisos de Bea')).toBeNull();
    expect(button(fixture, 'Retirar a Bea')).toBeNull();
    expect(fixture.nativeElement.querySelector('#member-search')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('Salir del tablero');

    board = testBoard({ archivedAt: '2026-11-27T00:00:00Z', memberCount: 3 });
    userId = 'owner';
    TestBed.resetTestingModule();
    const asOwner = await create();
    expect(button(asOwner, 'Pasar la propiedad a Bea')).toBeNull();
    expect(asOwner.nativeElement.textContent).not.toContain('Salir del tablero');
  });

  it('el perfil rellena las casillas y marcar una suelta lo convierte en «A medida»', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    page.openEdit(BEA);
    fixture.detectChanges();
    expect(page.draftProfile()).toBe('BASIC');
    page.selectProfile('COLLABORATOR');
    expect(page.draft()).toEqual(PROFILES[2].permissions);
    expect(page.draftProfile()).toBe('COLLABORATOR');
    page.toggle('BOARD_EDIT', true);
    expect(page.draftProfile()).toBe('CUSTOM');
    page.selectProfile('READER');
    expect(page.draft()).toEqual([]);
    fixture.detectChanges();
    const boxes = fixture.nativeElement.querySelectorAll('.member-editor input[type="checkbox"]');
    expect(boxes.length).toBe(12);
  });

  it('guarda los permisos con la version del miembro y relee la lista y el tablero', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    const changed = vi.fn();
    page.boardChanged.subscribe(changed);
    page.openEdit(BEA);
    page.selectProfile('COLLABORATOR');
    api.updateMemberPermissions.mockReturnValue(of(BEA));
    page.submitEditor();
    expect(api.updateMemberPermissions).toHaveBeenCalledWith('b', BEA, PROFILES[2].permissions);
    expect(api.listMembers).toHaveBeenCalledTimes(2);
    expect(changed).toHaveBeenCalled();
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Permisos de Bea actualizados.' });
  });

  it('con solo «Añadir y retirar miembros» se añade con un perfil fijo, sin casillas sueltas (PO-5)', async () => {
    board = memberView('CUSTOM', ['MEMBERS_MANAGE']);
    const fixture = await create();
    const page = fixture.componentInstance;
    expect(button(fixture, 'Cambiar permisos de Bea')).toBeNull();
    api.searchMemberCandidates.mockReturnValue(of([{ userId: 'u9', username: 'carla', displayName: 'Carla' }]));
    page.searchForm.setValue({ q: 'car' });
    page.searchCandidates();
    fixture.detectChanges();
    expect(api.searchMemberCandidates).toHaveBeenCalledWith('b', 'car');
    button(fixture, 'Elegir a Carla')!.click();
    fixture.detectChanges();
    const boxes: NodeListOf<HTMLInputElement> = fixture.nativeElement.querySelectorAll('.member-editor input[type="checkbox"]');
    expect([...boxes].every(b => b.disabled)).toBe(true);
    expect(page.profileOptions()).toEqual(['READER', 'BASIC', 'COLLABORATOR']);
    page.selectProfile('BASIC');
    api.addMember.mockReturnValue(of(member('u9', 'Carla', ['TASK_EDIT', 'TASK_MOVE'])));
    page.submitEditor();
    expect(api.addMember).toHaveBeenCalledWith('b', 'u9', ['TASK_EDIT', 'TASK_MOVE']);
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Carla se ha añadido al tablero.' });
  });

  it('el buscador pide al menos 2 letras antes de consultar', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    page.searchForm.setValue({ q: ' a ' });
    page.searchCandidates();
    expect(api.searchMemberCandidates).not.toHaveBeenCalled();
    fixture.detectChanges();
    // Se dice junto al buscador, no en un aviso flotante.
    expect(fixture.nativeElement.querySelector('#member-search-hint').textContent).toContain('al menos 2');
    expect(lastToast()).toBeUndefined();
  });

  it('pasar la propiedad pide confirmacion y la envia con la version del tablero', async () => {
    board = testBoard({ memberCount: 3 });
    userId = 'owner';
    const fixture = await create();
    const page = fixture.componentInstance;
    expect(button(fixture, 'Pasar la propiedad a Bea')).not.toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Salir del tablero');
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(false);
    page.transferTo(BEA);
    expect(api.transferOwnership).not.toHaveBeenCalled();
    expect(confirmSpy.mock.calls[0][0]).toContain('¿Pasar la propiedad de «Tablero» a Bea?');
    confirmSpy.mockReturnValue(true);
    api.transferOwnership.mockReturnValue(of(board));
    page.transferTo(BEA);
    expect(api.transferOwnership).toHaveBeenCalledWith(board, 'u3');
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Bea es ahora el propietario del tablero.' });
    confirmSpy.mockRestore();
  });

  it('a un miembro desactivado no se le puede pasar la propiedad', async () => {
    board = testBoard();
    userId = 'owner';
    api.listMembers.mockReturnValue(of([OWNER, { ...BEA, active: false }]));
    const fixture = await create();
    expect(fixture.nativeElement.textContent).toContain('desactivado');
    expect(button(fixture, 'Pasar la propiedad a Bea')).toBeNull();
    expect(button(fixture, 'Retirar a Bea')).not.toBeNull();
  });

  it('retirar pide confirmacion y envia la version del miembro', async () => {
    const fixture = await create();
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    api.removeMember.mockReturnValue(of(undefined));
    fixture.componentInstance.remove(BEA);
    expect(api.removeMember).toHaveBeenCalledWith('b', BEA);
    expect(lastToast()).toMatchObject({ kind: 'success', message: 'Bea ya no es miembro del tablero.' });
    confirmSpy.mockRestore();
  });

  it('si el servidor rechaza, explica el motivo sin reintentar y relee', async () => {
    const fixture = await create();
    const page = fixture.componentInstance;
    const changed = vi.fn();
    page.boardChanged.subscribe(changed);
    page.openEdit(BEA);
    page.selectProfile('READER');
    api.updateMemberPermissions.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { code: 'RESOURCE_VERSION_CONFLICT', message: 'El dato ha cambiado. Recarga.' }
    })));
    page.submitEditor();
    expect(api.updateMemberPermissions).toHaveBeenCalledTimes(1);
    expect(lastToast()).toMatchObject({ kind: 'error', message: 'El dato ha cambiado. Recarga.' });
    expect(page.editor()).toBeNull();
    expect(api.listMembers).toHaveBeenCalledTimes(2);
    expect(changed).toHaveBeenCalled();

    page.openEdit(BEA);
    page.selectProfile('READER');
    api.updateMemberPermissions.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { code: 'INSUFFICIENT_PERMISSIONS', message: 'x' }
    })));
    page.submitEditor();
    expect(lastToast()?.message).toContain('Ya no tienes permiso para hacer esto');
  });
});
