package com.pgmangement1.pg_manager.entity;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Data
@Table(name = "pg_property")
public class Pg {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    private String address;

    private String phone;
}
