import type { BoardResponse } from '../../core/services/board-api.service';
import { ALL_PERMISSIONS, AccessType, BoardPermission } from './board-permissions';

/** Tablero de prueba visto por su propietario, con los 12 permisos. Se cambia lo que haga falta con {@code overrides}. */
export function testBoard(overrides: Partial<BoardResponse> = {}): BoardResponse {
  return {
    id: 'b', name: 'Tablero', description: null, ownerId: 'u1', ownerDisplayName: null, createdAt: '', updatedAt: '',
    archivedAt: null, version: 3, memberCount: 1, accessType: 'OWNER', permissions: [...ALL_PERMISSIONS], readOnly: false,
    ...overrides
  };
}

/** El mismo tablero visto por un miembro con esos permisos. */
export function memberView(accessType: AccessType, permissions: BoardPermission[],
                           overrides: Partial<BoardResponse> = {}): BoardResponse {
  return testBoard({ ownerId: 'owner', accessType, permissions, memberCount: 2, ...overrides });
}
