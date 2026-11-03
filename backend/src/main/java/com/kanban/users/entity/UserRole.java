package com.kanban.users.entity;

/**
 * Roles disponibles en la aplicacion Kanban.
 *
 * Se almacena como String en la base de datos (columna role VARCHAR).
 * La restriccion CHECK en V2__create_app_user.sql garantiza la integridad
 * a nivel de BD: solo se admiten los valores 'ADMIN' y 'USER'.
 *
 * Spring Security utiliza el prefijo "ROLE_" internamente, pero aqui
 * almacenamos solo el nombre del rol (ADMIN, USER). La conversion al
 * formato de Spring Security se realiza en KanbanUserDetailsService.
 */
public enum UserRole {
    ADMIN,
    USER
}
