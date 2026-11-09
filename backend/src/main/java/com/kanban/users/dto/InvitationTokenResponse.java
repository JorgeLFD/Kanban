package com.kanban.users.dto;

/**
 * DTO que devuelve el token de invitacion en texto plano al administrador.
 *
 * Este es el UNICO momento en que el token es visible: justo despues de
 * generarlo. El administrador debe comunicarselo al usuario por un canal
 * seguro. Despues, solo se almacena el hash.
 *
 * El token se incluye en esta respuesta exclusivamente para que el
 * administrador pueda entregarlo manualmente en esta fase de desarrollo.
 * En una version futura, este campo se eliminara y el token se enviara
 * por correo electronico directamente al usuario.
 */
public record InvitationTokenResponse(
        String username,
        String token,
        String expiresAt
) {}
