package com.pgmangement1.pg_manager.entity;

import com.pgmangement1.pg_manager.security.Permission;
import com.pgmangement1.pg_manager.security.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;

/** The Main Owner's choice for one role and one permission in one PG. Missing rows mean "use the default". */
@Entity
@Data
@Table(name = "role_permission",
        uniqueConstraints = @UniqueConstraint(columnNames = {"pg_id", "role_name", "permission_name"}))
public class RolePermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "pg_id")
    private Pg pg;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_name", nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "permission_name", nullable = false)
    private Permission permission;

    @Column(nullable = false)
    private boolean granted;
}