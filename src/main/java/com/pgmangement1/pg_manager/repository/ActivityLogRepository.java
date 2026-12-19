package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.ActivityLog;
import org.springframework.data.repository.Repository;

/** Deliberately offers nothing but "save": there is no way to change or delete a log entry through the app. */
public interface ActivityLogRepository extends Repository<ActivityLog, Long> {

    <S extends ActivityLog> S save(S entry);
}