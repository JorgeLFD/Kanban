package com.kanban.users.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidad JPA que representa a un usuario de la aplicacion.
 *
 * Mapea la tabla app_user (migraciones V2 y V3).
 *
 * Decisiones:
 * - UUID generado por Hibernate en Java (GenerationType.UUID).
 * - @Enumerated(EnumType.STRING): almacena "ADMIN" o "USER" en la BD.
 * - password_hash y invitation_token_hash nunca se devuelven en las
 *   respuestas de la API (los DTOs de respuesta no incluyen esos campos).
 * - El constructor protegido sin argumentos se reserva para JPA; las nuevas
 *   instancias se crean mediante el constructor con email o newUser().
 * - invitation_token_hash: hash BCrypt del token de invitacion.
 *   NULL cuando no hay invitacion pendiente.
 * - invitation_token_expires_at: caducidad del token.
 */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotBlank
    @Size(min = 3, max = 50)
    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash")
    private String passwordHash;

    @NotBlank
    @Email
    @Size(max = 255)
    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @NotBlank
    @Size(max = 100)
    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20, updatable = false)
    private UserRole role;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Opcion de la interfaz «Mostrar flechas para mover tareas» (V11). Desactivada por defecto. */
    @Column(name = "show_move_arrows", nullable = false)
    private boolean showMoveArrows;

    /** Hash BCrypt del token de invitacion. NULL cuando no hay token activo. */
    @Column(name = "invitation_token_hash")
    private String invitationTokenHash;

    /** Caducidad del token de invitacion. NULL cuando no hay token activo. */
    @Column(name = "invitation_token_expires_at")
    private Instant invitationTokenExpiresAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void preUpdate() {
        this.updatedAt = Instant.now();
    }

    // --- Constructores ---

    protected AppUser() {
        // Requerido por JPA
    }

    public AppUser(String username, String passwordHash, String displayName,
                   UserRole role, String email) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.role = role;
        this.active = true;
        this.email = email;
    }

    /**
     * Factory method para crear un nuevo usuario SIN contrasena inicial.
     * La contrasena se establecera posteriormente mediante token de invitacion.
     * Se usa en lugar de un segundo constructor para evitar ambiguedad de firmas.
     */
    public static AppUser newUser(String username, String email, String displayName, UserRole role) {
        AppUser u = new AppUser();
        u.username = username;
        u.email = email;
        u.displayName = displayName;
        u.role = role;
        u.active = true;
        return u;
    }

    // --- Getters y setters ---

    public UUID getId() { return id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public UserRole getRole() { return role; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public boolean isShowMoveArrows() { return showMoveArrows; }
    public void setShowMoveArrows(boolean showMoveArrows) { this.showMoveArrows = showMoveArrows; }

    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public String getInvitationTokenHash() { return invitationTokenHash; }
    public void setInvitationTokenHash(String invitationTokenHash) {
        this.invitationTokenHash = invitationTokenHash;
    }

    public Instant getInvitationTokenExpiresAt() { return invitationTokenExpiresAt; }
    public void setInvitationTokenExpiresAt(Instant invitationTokenExpiresAt) {
        this.invitationTokenExpiresAt = invitationTokenExpiresAt;
    }

    /** Invalida el token de invitacion poniendo ambos campos a null. */
    public void clearInvitationToken() {
        this.invitationTokenHash = null;
        this.invitationTokenExpiresAt = null;
    }
}
