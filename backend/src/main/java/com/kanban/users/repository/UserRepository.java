package com.kanban.users.repository;

import com.kanban.users.entity.AppUser;
import com.kanban.users.entity.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repositorio JPA para la entidad AppUser.
 *
 * Spring Data JPA genera automaticamente la implementacion en tiempo de
 * ejecucion. Solo necesitamos declarar los metodos de consulta que
 * necesitamos ademas de los heredados de JpaRepository (save, findById,
 * findAll, delete, etc.).
 */
@Repository
public interface UserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * Busca un usuario por nombre de usuario.
     * Utilizado por KanbanUserDetailsService durante la autenticacion.
     */
    Optional<AppUser> findByUsername(String username);

    /**
     * Comprueba si existe un usuario con el nombre de usuario dado.
     * Utilizado para evitar duplicados al crear usuarios.
     */
    boolean existsByUsername(String username);

    /**
     * Comprueba si existe un usuario con el email dado.
     * Utilizado para evitar duplicados al crear o editar usuarios.
     */
    boolean existsByEmail(String email);

    /**
     * Comprueba si existe un usuario con el email dado y un id diferente.
     * Utilizado al editar para no colisionar con el propio usuario.
     */
    boolean existsByEmailAndIdNot(String email, UUID id);

    /**
     * Comprueba si existe un usuario con el username dado y un id diferente.
     * Utilizado al editar para no colisionar con el propio usuario.
     */
    boolean existsByUsernameAndIdNot(String username, UUID id);

    /**
     * Comprueba si existe al menos un usuario con el rol dado.
     * Utilizado por AdminInitializer para evitar crear un segundo administrador.
     */
    boolean existsByRole(UserRole role);

    /**
     * Cuenta los administradores globales activos.
     * Usado para proteger al ultimo administrador activo de desactivacion.
     */
    @Query("SELECT COUNT(u) FROM AppUser u WHERE u.role = 'ADMIN' AND u.active = true")
    long countActiveAdmins();
}
