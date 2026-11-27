package com.kanban.boards.entity;

import com.kanban.users.entity.AppUser;
import jakarta.persistence.*;
import org.hibernate.annotations.OptimisticLock;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "board")
public class Board {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    /** Cambia solo al pasar la propiedad (diseño 2b §4.8); cuenta para {@code @Version}. */
    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "owner_id", insertable = false, updatable = false)
    private AppUser owner;
    @Column(nullable = false, length = 255) private String name;
    @Column(columnDefinition = "TEXT") private String description;
    @Column(name = "archived_at") private Instant archivedAt;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @OptimisticLock(excluded = true)
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Version @Column(nullable = false) private long version;

    protected Board() { }
    public Board(UUID ownerId, String name, String description) { this.ownerId = ownerId; this.name = name; this.description = description; }
    @PrePersist void onCreate() { Instant now = Instant.now(); createdAt = now; updatedAt = now; }
    public UUID getId() { return id; } public UUID getOwnerId() { return ownerId; } public AppUser getOwner() { return owner; }
    /** Pasa la propiedad. El trigger diferido del propietario exige en el commit que el nuevo tenga los 12 permisos. */
    public void transferOwnershipTo(AppUser newOwner) { this.ownerId = newOwner.getId(); this.owner = newOwner; }
    public String getName() { return name; } public void setName(String name) { this.name = name; }
    public String getDescription() { return description; } public void setDescription(String description) { this.description = description; }
    public Instant getArchivedAt() { return archivedAt; } public void setArchivedAt(Instant archivedAt) { this.archivedAt = archivedAt; }
    public Instant getCreatedAt() { return createdAt; } public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; } public long getVersion() { return version; }
}