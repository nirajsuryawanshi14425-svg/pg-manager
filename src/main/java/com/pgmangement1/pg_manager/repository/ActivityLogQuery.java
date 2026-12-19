package com.pgmangement1.pg_manager.repository;

import com.pgmangement1.pg_manager.entity.ActivityLog;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read-only searching of the log, with the filters of the Activity History page. */
@Repository
public class ActivityLogQuery {

    public record Filter(List<Long> pgIds, LocalDateTime from, LocalDateTime toExclusive, String userId,
                         String action, String module, boolean newestFirst) {
    }

    public record Result(List<ActivityLog> rows, long total) {
    }

    @PersistenceContext
    private EntityManager entityManager;

    public Result search(Filter filter, int page, int size) {
        if (filter.pgIds().isEmpty()) {
            return new Result(List.of(), 0);
        }

        StringBuilder where = new StringBuilder(" where a.pgId in :pgIds");
        Map<String, Object> params = new HashMap<>();
        params.put("pgIds", filter.pgIds());

        if (filter.from() != null) {
            where.append(" and a.createdAt >= :from");
            params.put("from", filter.from());
        }
        if (filter.toExclusive() != null) {
            where.append(" and a.createdAt < :to");
            params.put("to", filter.toExclusive());
        }
        if (filter.userId() != null && !filter.userId().isBlank()) {
            if ("SYSTEM".equals(filter.userId())) {
                where.append(" and a.userId is null");
            } else {
                where.append(" and a.userId = :userId");
                params.put("userId", Long.valueOf(filter.userId()));
            }
        }
        if (filter.action() != null && !filter.action().isBlank()) {
            where.append(" and a.actionType = :action");
            params.put("action", filter.action());
        }
        if (filter.module() != null && !filter.module().isBlank()) {
            where.append(" and a.moduleName = :module");
            params.put("module", filter.module());
        }

        String order = filter.newestFirst()
                ? " order by a.createdAt desc, a.id desc"
                : " order by a.createdAt asc, a.id asc";

        TypedQuery<Long> count = entityManager.createQuery(
                "select count(a) from ActivityLog a" + where, Long.class);
        params.forEach(count::setParameter);
        long total = count.getSingleResult();

        TypedQuery<ActivityLog> query = entityManager.createQuery(
                "select a from ActivityLog a" + where + order, ActivityLog.class);
        params.forEach(query::setParameter);
        query.setFirstResult(page * size);
        query.setMaxResults(size);

        return new Result(query.getResultList(), total);
    }

    /** People who appear in the log of these PGs: [userId, userName]. */
    @SuppressWarnings("unchecked")
    public List<Object[]> people(List<Long> pgIds) {
        if (pgIds.isEmpty()) {
            return List.of();
        }
        return entityManager.createQuery(
                        "select distinct a.userId, a.userName from ActivityLog a "
                                + "where a.pgId in :pgIds and a.userId is not null order by a.userName")
                .setParameter("pgIds", pgIds)
                .getResultList();
    }
}