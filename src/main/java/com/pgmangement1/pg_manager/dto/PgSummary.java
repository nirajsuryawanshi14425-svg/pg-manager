package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.entity.Pg;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class PgSummary {

    private Pg pg;
    private long rooms;
    private long tenants;
}
