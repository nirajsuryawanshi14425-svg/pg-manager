package com.pgmangement1.pg_manager.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class BackupFile {
    private String name;
    private long sizeKb;
    private LocalDateTime modified;
}
