import type { BoardResponse, ColumnResponse } from '../../core/services/board-api.service';

/** Los 12 permisos de un miembro (especificacion 2b §4), en el orden del catalogo del servidor (BoardPermission.java). */
export type BoardPermission =
  | 'TASK_EDIT' | 'TASK_MOVE' | 'TASK_ARCHIVE' | 'TASK_DELETE'
  | 'COLUMN_MANAGE' | 'COLUMN_DELETE' | 'SWIMLANE_MANAGE' | 'SWIMLANE_DELETE'
  | 'BOARD_EDIT' | 'BOARD_ARCHIVE'
  | 'MEMBERS_MANAGE' | 'PERMISSIONS_MANAGE';

/** Perfil fijo, «A medida» (CUSTOM) o propietario. */
export type MemberProfile = 'OWNER' | 'READER' | 'BASIC' | 'COLLABORATOR' | 'CUSTOM';

/** Tipo de acceso al tablero de quien lo pide (diseno 2b §6.1). ADMIN: administrador de la plataforma, solo lectura. */
export type AccessType = MemberProfile | 'ADMIN';

/** Grupos del catalogo, para el dialogo de permisos (especificacion 2b §4). */
export const PERMISSION_GROUPS: ReadonlyArray<{ label: string; permissions: ReadonlyArray<{ code: BoardPermission; label: string }> }> = [
  {
    label: 'Tareas', permissions: [
      { code: 'TASK_EDIT', label: 'Crear y editar tareas' },
      { code: 'TASK_MOVE', label: 'Mover tareas' },
      { code: 'TASK_ARCHIVE', label: 'Archivar y restaurar tareas' },
      { code: 'TASK_DELETE', label: 'Eliminar tareas' }
    ]
  },
  {
    label: 'Configuración', permissions: [
      { code: 'COLUMN_MANAGE', label: 'Gestionar columnas' },
      { code: 'COLUMN_DELETE', label: 'Eliminar columnas' },
      { code: 'SWIMLANE_MANAGE', label: 'Gestionar swimlanes' },
      { code: 'SWIMLANE_DELETE', label: 'Eliminar swimlanes' }
    ]
  },
  {
    label: 'Administración', permissions: [
      { code: 'BOARD_EDIT', label: 'Editar el tablero' },
      { code: 'BOARD_ARCHIVE', label: 'Archivar y restaurar el tablero' }
    ]
  },
  {
    label: 'Colaboración', permissions: [
      { code: 'MEMBERS_MANAGE', label: 'Añadir y retirar miembros' },
      { code: 'PERMISSIONS_MANAGE', label: 'Cambiar permisos de otros miembros' }
    ]
  }
];

/** Todos los permisos, en el orden del catalogo. */
export const ALL_PERMISSIONS: readonly BoardPermission[] = PERMISSION_GROUPS.flatMap(g => g.permissions.map(p => p.code));

const ACCESS_LABELS: Record<AccessType, string> = {
  OWNER: 'Propietario',
  READER: 'Lector',
  BASIC: 'Básico',
  COLLABORATOR: 'Colaborador',
  CUSTOM: 'A medida',
  ADMIN: 'Solo lectura (administrador)'
};

/** Texto del tipo de acceso o del perfil: «Propietario», el nombre del perfil o «A medida». */
export function accessLabel(accessType: string): string {
  return ACCESS_LABELS[accessType as AccessType] ?? accessType;
}

/**
 * Regla del servidor (diseno 2b §6.2): solo un miembro, en un tablero activo, con el permiso guardado. El ADMIN de la
 * plataforma nunca escribe. La pantalla solo evita ofrecer lo que se va a rechazar; quien decide es el servidor.
 */
export function can(board: BoardResponse | null, permission: BoardPermission): boolean {
  return !!board && !board.readOnly && !board.archivedAt && board.permissions.includes(permission);
}

/** Restaurar un tablero archivado: la unica escritura posible en un tablero archivado. */
export function canRestoreBoard(board: BoardResponse | null): boolean {
  return !!board && !board.readOnly && !!board.archivedAt && board.permissions.includes('BOARD_ARCHIVE');
}

/** Archivar o restaurar una columna exige tambien archivar tareas (especificacion 2b §4). */
export function canArchiveColumn(board: BoardResponse | null): boolean {
  return can(board, 'COLUMN_MANAGE') && can(board, 'TASK_ARCHIVE');
}

/** Eliminar una columna con tareas (activas o archivadas) exige tambien eliminar tareas. */
export function canDeleteColumn(board: BoardResponse | null, column: ColumnResponse): boolean {
  return can(board, 'COLUMN_DELETE') && (column.totalTaskCount === 0 || can(board, 'TASK_DELETE'));
}

/** «Gestionar miembros»: cualquiera de los dos permisos de colaboracion (cada parte del dialogo pide el suyo). */
export function canManageMembers(board: BoardResponse | null): boolean {
  return can(board, 'MEMBERS_MANAGE') || can(board, 'PERMISSIONS_MANAGE');
}

/** Pasar la propiedad: solo el propietario, en un tablero activo (diseno 2b §4.8 y §4.9). */
export function canTransferOwnership(board: BoardResponse | null): boolean {
  return !!board && !board.readOnly && !board.archivedAt && board.accessType === 'OWNER';
}

/** Salir del tablero: cualquier miembro salvo el propietario; tambien con el tablero archivado (PO-3). */
export function canLeave(board: BoardResponse | null): boolean {
  return !!board && !board.readOnly && board.accessType !== 'OWNER' && board.accessType !== 'ADMIN';
}

/** Sin ningun permiso de escritura: Lector, o cualquier miembro de un tablero archivado, o el ADMIN. */
export function isReadOnlyFor(board: BoardResponse | null): boolean {
  return !board || board.readOnly || !!board.archivedAt || board.permissions.length === 0;
}

/**
 * Perfil que corresponde a un conjunto de permisos (PO-1): el perfil fijo que coincide exactamente o «A medida». Las
 * plantillas son las que entrega el servidor (GET /api/board-profiles).
 */
export function profileFor(permissions: readonly BoardPermission[],
                           profiles: ReadonlyArray<{ code: string; permissions: readonly BoardPermission[] }>): MemberProfile {
  const granted = new Set(permissions);
  const match = profiles.find(p => p.permissions.length === granted.size && p.permissions.every(code => granted.has(code)));
  return (match?.code as MemberProfile | undefined) ?? 'CUSTOM';
}

/** Ordena unos permisos como el catalogo, sin repetidos. */
export function sortPermissions(permissions: Iterable<BoardPermission>): BoardPermission[] {
  const set = new Set(permissions);
  return ALL_PERMISSIONS.filter(p => set.has(p));
}

/** Mensaje de un 403 en un tablero: casi siempre, alguien acaba de cambiar los permisos de quien lo intenta. */
export const PERMISSION_LOST_MESSAGE =
  'Ya no tienes permiso para hacer esto: puede que te hayan cambiado los permisos. Se ha actualizado el tablero.';
