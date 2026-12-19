package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.security.Role;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class MemberRow {

    private Long membershipId;
    private Long userId;
    private String fullName;
    private String email;
    private String mobile;
    private String designation;
    private Role role;
    private String status;
    private LocalDateTime lastLoginAt;
    private boolean self;
}