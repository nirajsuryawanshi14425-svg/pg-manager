package com.pgmangement1.pg_manager.dto;

import com.pgmangement1.pg_manager.entity.Room;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class RoomView {

    private Room room;
    private long occupied;
    private int vacant;
    private String status;
    private List<String> tenantNames;
}
