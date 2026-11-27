import { ColumnResponse } from '../../core/services/board-api.service';
import {
  ALL_PERMISSIONS, BoardPermission, accessLabel, can, canArchiveColumn, canDeleteColumn, canLeave, canManageMembers,
  canRestoreBoard, canTransferOwnership, isReadOnlyFor, profileFor
} from './board-permissions';
import { memberView, testBoard } from './test-boards';

const PROFILES: Array<{ code: string; permissions: BoardPermission[] }> = [
  { code: 'READER', permissions: [] },
  { code: 'BASIC', permissions: ['TASK_EDIT', 'TASK_MOVE'] },
  { code: 'COLLABORATOR', permissions: ['TASK_EDIT', 'TASK_MOVE', 'TASK_ARCHIVE', 'TASK_DELETE', 'COLUMN_MANAGE', 'SWIMLANE_MANAGE'] }
];

function column(totalTaskCount: number): ColumnResponse {
  return {
    id: 'c', boardId: 'b', name: 'c', position: 0, wipLimit: null, wipMode: 'FLEXIBLE', archivedAt: null, version: 0,
    activeTaskCount: 0, wipExceeded: false, readOnly: false, warning: null, totalTaskCount
  };
}

describe('can (diseno 2b §6.2)', () => {
  it('permite solo los permisos guardados, en un tablero activo', () => {
    const basic = memberView('BASIC', ['TASK_EDIT', 'TASK_MOVE']);
    expect(can(basic, 'TASK_EDIT')).toBe(true);
    expect(can(basic, 'TASK_MOVE')).toBe(true);
    expect(can(basic, 'TASK_ARCHIVE')).toBe(false);
    expect(can(null, 'TASK_EDIT')).toBe(false);
  });

  it('un tablero archivado no permite nada salvo restaurarlo con BOARD_ARCHIVE', () => {
    const archived = testBoard({ archivedAt: '2026-11-27T00:00:00Z' });
    for (const p of ALL_PERMISSIONS) expect(can(archived, p)).toBe(false);
    expect(canRestoreBoard(archived)).toBe(true);
    expect(canRestoreBoard(memberView('CUSTOM', ['TASK_EDIT'], { archivedAt: '2026-11-27T00:00:00Z' }))).toBe(false);
    expect(canRestoreBoard(testBoard())).toBe(false);
  });

  it('el ADMIN de la plataforma no escribe nunca', () => {
    const admin = testBoard({ accessType: 'ADMIN', permissions: [], readOnly: true });
    for (const p of ALL_PERMISSIONS) expect(can(admin, p)).toBe(false);
    expect(canManageMembers(admin)).toBe(false);
    expect(canLeave(admin)).toBe(false);
    expect(canTransferOwnership(admin)).toBe(false);
    expect(isReadOnlyFor(admin)).toBe(true);
  });

  it('las operaciones dobles piden los dos permisos', () => {
    expect(canArchiveColumn(memberView('CUSTOM', ['COLUMN_MANAGE']))).toBe(false);
    expect(canArchiveColumn(memberView('CUSTOM', ['TASK_ARCHIVE']))).toBe(false);
    expect(canArchiveColumn(memberView('CUSTOM', ['COLUMN_MANAGE', 'TASK_ARCHIVE']))).toBe(true);
    const deleteOnly = memberView('CUSTOM', ['COLUMN_DELETE']);
    expect(canDeleteColumn(deleteOnly, column(0))).toBe(true);
    expect(canDeleteColumn(deleteOnly, column(3))).toBe(false);
    expect(canDeleteColumn(memberView('CUSTOM', ['COLUMN_DELETE', 'TASK_DELETE']), column(3))).toBe(true);
  });

  it('gestionar miembros con cualquiera de los dos permisos; pasar la propiedad y salir segun el acceso', () => {
    expect(canManageMembers(memberView('CUSTOM', ['MEMBERS_MANAGE']))).toBe(true);
    expect(canManageMembers(memberView('CUSTOM', ['PERMISSIONS_MANAGE']))).toBe(true);
    expect(canManageMembers(memberView('COLLABORATOR', PROFILES[2].permissions))).toBe(false);
    expect(canTransferOwnership(testBoard())).toBe(true);
    // El antiguo propietario conserva los 12 permisos, pero ya no puede pasar la propiedad (criterio 13).
    expect(canTransferOwnership(memberView('CUSTOM', [...ALL_PERMISSIONS]))).toBe(false);
    expect(canLeave(testBoard())).toBe(false);
    expect(canLeave(memberView('READER', []))).toBe(true);
    expect(canLeave(memberView('READER', [], { archivedAt: '2026-11-27T00:00:00Z' }))).toBe(true);
  });

  it('un Lector es de solo lectura', () => {
    expect(isReadOnlyFor(memberView('READER', []))).toBe(true);
    expect(isReadOnlyFor(memberView('BASIC', ['TASK_EDIT', 'TASK_MOVE']))).toBe(false);
  });
});

describe('profileFor y accessLabel (PO-1)', () => {
  it('deduce el perfil fijo que coincide exactamente, en cualquier orden', () => {
    expect(profileFor([], PROFILES)).toBe('READER');
    expect(profileFor(['TASK_MOVE', 'TASK_EDIT'], PROFILES)).toBe('BASIC');
    expect(profileFor([...PROFILES[2].permissions].reverse(), PROFILES)).toBe('COLLABORATOR');
  });

  it('cualquier otro conjunto es «A medida», tambien los 12 permisos', () => {
    expect(profileFor(['TASK_EDIT'], PROFILES)).toBe('CUSTOM');
    expect(profileFor(['TASK_EDIT', 'TASK_MOVE', 'BOARD_EDIT'], PROFILES)).toBe('CUSTOM');
    expect(profileFor([...ALL_PERMISSIONS], PROFILES)).toBe('CUSTOM');
  });

  it('muestra «Propietario», el nombre del perfil o «A medida»', () => {
    expect(accessLabel('OWNER')).toBe('Propietario');
    expect(accessLabel('READER')).toBe('Lector');
    expect(accessLabel('BASIC')).toBe('Básico');
    expect(accessLabel('COLLABORATOR')).toBe('Colaborador');
    expect(accessLabel('CUSTOM')).toBe('A medida');
  });
});
