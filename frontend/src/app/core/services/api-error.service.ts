import { Injectable } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

/**
 * Traduce los codigos de error del backend a mensajes en espanol.
 *
 * Los codigos son estables (definidos en ErrorCode.java).
 * No uses err.error.message directamente en los componentes:
 * centraliza aqui la traduccion para facilitar cambios futuros.
 */
@Injectable({ providedIn: 'root' })
export class ApiErrorService {

  /**
   * Extrae el mensaje legible de un error HTTP.
   * Si el backend devuelve un codigo conocido, usa el mensaje del backend.
   * Si no, devuelve un mensaje generico seguro.
   */
  getMessage(error: HttpErrorResponse): string {
    const code: string | undefined = error.error?.code;
    const backendMessage: string | undefined = error.error?.message;

    if (code) {
      // El backend devolvio un codigo funcional — usamos su mensaje directamente
      // porque ya esta redactado en espanol orientado al usuario.
      return backendMessage ?? this.fallbackForCode(code);
    }

    // Sin codigo estructurado: errores de red o respuestas inesperadas
    if (error.status === 0) {
      return 'No se puede conectar con el servidor. Verifica tu conexion.';
    }
    if (error.status === 403) {
      return 'No tienes permiso para realizar esta operacion.';
    }
    if (error.status === 404) {
      return 'El recurso solicitado no existe.';
    }
    return 'Se ha producido un error inesperado. Intentalo de nuevo.';
  }

  /**
   * Devuelve true si el error tiene el codigo funcional indicado.
   * Util para mostrar errores junto al campo especifico del formulario.
   */
  hasCode(error: HttpErrorResponse, code: string): boolean {
    return error.error?.code === code;
  }

  /**
   * Mensajes de reserva para codigos conocidos, por si el backend
   * no devuelve un campo 'message' en la respuesta.
   */
  private fallbackForCode(code: string): string {
    const messages: Record<string, string> = {
      INVALID_CREDENTIALS:      'El usuario o la contrasena no son correctos.',
      ACCOUNT_DISABLED:         'Tu cuenta esta desactivada. Contacta con el administrador.',
      USERNAME_ALREADY_EXISTS:  'Ya existe un usuario con ese nombre de usuario.',
      EMAIL_ALREADY_EXISTS:     'Ya existe un usuario con ese correo electronico.',
      USER_NOT_FOUND:           'El usuario no existe.',
      LAST_ACTIVE_ADMIN:        'No se puede realizar esta operacion: debe existir al menos un administrador activo.',
      SELF_DEACTIVATION:        'No puedes desactivar tu propia cuenta.',
      WRONG_CURRENT_PASSWORD:   'La contrasena actual no es correcta.',
      INVITATION_TOKEN_INVALID: 'El enlace de invitacion no es valido.',
      INVITATION_TOKEN_EXPIRED: 'El enlace de invitacion ha caducado. Solicita uno nuevo al administrador.',
      INVITATION_TOKEN_USED:    'Este enlace de invitacion ya ha sido utilizado.',
      VALIDATION_ERROR:         'Los datos introducidos no son validos.',
      TASK_NOT_FOUND:           'La tarea no existe o no esta disponible.',
      INTERNAL_ERROR:           'Se ha producido un error inesperado. Intentalo de nuevo.',
    };
    return messages[code] ?? 'Se ha producido un error inesperado. Intentalo de nuevo.';
  }
}
