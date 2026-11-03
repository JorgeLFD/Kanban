package com.kanban.users.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidad JPA que representa a un usuario de la aplicacion.
 *
 * Mapea la tabla app_user creada por la migracion V2.
 *
 * Decisiones:
 * - UUID generado por Hibernate en Java (GenerationType.UUID),
 *   coherente con la migracion que no define DEFAULT en la columna id.
 * - @Enumerated(EnumType.STRING): almacena "ADMIN" o "USER" en la BD,
 *   nunca un numero ordinal que cambiaria si se reordena el enum.
 * - password_hash nunca se devuelve en las respuestas de la API
 *   (los DTOs de respuesta no incluyen ese campo).
 * - @Column(updatable=false) en created_at: la fecha de creacion no
 *   debe modificarse una vez establecida.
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

    @NotBlank
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @NotBlank
    @Size(max = 100)
    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private UserRole role;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Establece las fechas de auditoria antes de la primera persistencia.
     * @PrePersist se invoca automaticamente por JPA antes de INSERT.
     */
    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Actualiza la fecha de modificacion antes de cada UPDATE.
     * @PreUpdate se invoca automaticamente por JPA antes de UPDATE.
     */
    @PreUpdate
    void preUpdate() {
        this.updatedAt = Instant.now();
    }

    // --- Constructores ---

    protected AppUser() {
        // Requerido por JPA
    }

    public AppUser(String username, String passwordHash, String displayName, UserRole role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.role = role;
        this.active = true;
    }

    // --- Getters y setters ---

    public UUID getId() { return id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }

    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
