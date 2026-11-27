package com.kanban.boards.realtime;

import java.util.UUID;

/**
 * Un usuario deja de ser miembro de un tablero (lo retiran o sale). Tras el commit se cierran sus conexiones
 * suscritas a ese tablero con el código 4403 (diseño 2b §5.2). Si hay rollback no se corta nada.
 */
public record BoardAccessRevoked(UUID boardId, String username) { }
