package com.pgmangement1.pg_manager.service;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.audit.AuditValues;
import com.pgmangement1.pg_manager.entity.ActivityLog;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.repository.ActivityLogRepository;
import com.pgmangement1.pg_manager.security.AppUserDetails;
import com.pgmangement1.pg_manager.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Writes the activity log. Every method must be called inside the transaction of the action it describes
 * (propagation MANDATORY), so the action and its log entry are saved together or not at all.
 */
@Service
public class AuditLogService {

    private static final int MAX_VALUES = 4000;
    private static final int MAX_TEXT = 500;

    private final ActivityLogRepository repository;

    public AuditLogService(ActivityLogRepository repository) {
        this.repository = repository;
    }

    /** By the signed-in person. The name always comes from the login session, never from a form. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, Pg pg, Long recordId, String description,
                       Map<String, String> before, Map<String, String> after) {
        write(action, pg, signedInId(), signedInName(), recordId, description, before, after, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, Pg pg, Long recordId, String description,
                       Map<String, String> before, Map<String, String> after, String reason) {
        write(action, pg, signedInId(), signedInName(), recordId, description, before, after, reason);
    }

    /** For things the application does by itself, such as creating the rent records. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSystem(AuditAction action, Pg pg, Long recordId, String description,
                             Map<String, String> before, Map<String, String> after) {
        write(action, pg, null, "System", recordId, description, before, after, null);
    }

    /** For the few moments when nobody is signed in yet but the person is proven by the server: first setup, invitation. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordAs(Long userId, String userName, AuditAction action, Pg pg, Long recordId, String description,
                         Map<String, String> before, Map<String, String> after) {
        write(action, pg, userId, userName, recordId, description, before, after, null);
    }

    private Long signedInId() {
        AppUserDetails actor = CurrentUser.principalOrNull();
        return actor == null ? null : actor.getId();
    }

    private String signedInName() {
        AppUserDetails actor = CurrentUser.principalOrNull();
        return actor == null ? "System" : actor.getFullName();
    }

    private void write(AuditAction action, Pg pg, Long userId, String userName, Long recordId, String description,
                       Map<String, String> before, Map<String, String> after, String reason) {
        ActivityLog entry = new ActivityLog();
        entry.setPgId(pg == null ? null : pg.getId());
        entry.setPgName(pg == null ? null : pg.getName());
        entry.setUserId(userId);
        entry.setUserName(userName);
        entry.setActionType(action.getCode());
        entry.setModuleName(action.getModule());
        entry.setRecordId(recordId);
        entry.setDescription(cut(description, MAX_TEXT));
        entry.setOldValues(cut(AuditValues.text(before), MAX_VALUES));
        entry.setNewValues(cut(AuditValues.text(after), MAX_VALUES));
        entry.setReason(cut(reason, MAX_TEXT));
        entry.setCreatedAt(LocalDateTime.now());
        repository.save(entry);
    }

    private String cut(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}