package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.audit.AuditAction;
import com.pgmangement1.pg_manager.entity.ActivityLog;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.repository.ActivityLogQuery;
import com.pgmangement1.pg_manager.security.AccessService;
import com.pgmangement1.pg_manager.security.Permission;
import com.pgmangement1.pg_manager.service.PgService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Activity History page. Read-only: there is no way to change or delete an entry. */
@Controller
@RequestMapping("/activity")
public class ActivityController {

    private static final int PAGE_SIZE = 50;

    private final ActivityLogQuery query;
    private final PgService pgService;
    private final AccessService access;

    public ActivityController(ActivityLogQuery query, PgService pgService, AccessService access) {
        this.query = query;
        this.pgService = pgService;
        this.access = access;
    }

    @GetMapping
    public String page(@RequestParam(required = false) String pg,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @RequestParam(required = false) String user,
                       @RequestParam(required = false) String action,
                       @RequestParam(required = false) String module,
                       @RequestParam(defaultValue = "newest") String order,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {

        // only the PGs where this person may view the activity log
        List<Pg> allowed = pgService.all().stream()
                .filter(p -> access.canIn(p.getId(), Permission.VIEW_ACTIVITY))
                .toList();
        List<Long> allowedIds = allowed.stream().map(Pg::getId).toList();

        String selectedPg = pg == null || pg.isBlank() ? String.valueOf(pgService.currentId()) : pg;
        List<Long> pgIds = allowedIds;
        if (!"all".equals(selectedPg)) {
            Long wanted = parseLong(selectedPg);
            if (wanted != null && allowedIds.contains(wanted)) {
                pgIds = List.of(wanted);
            } else {
                selectedPg = "all";
            }
        }

        String selectedUser = "SYSTEM".equals(user) || parseLong(user) != null ? user : null;
        String selectedAction = isAction(action) ? action : null;
        String selectedModule = AuditAction.modules().contains(module) ? module : null;
        boolean newestFirst = !"oldest".equals(order);

        ActivityLogQuery.Result result = query.search(
                new ActivityLogQuery.Filter(pgIds,
                        from == null ? null : from.atStartOfDay(),
                        to == null ? null : to.plusDays(1).atStartOfDay(),
                        selectedUser, selectedAction, selectedModule, newestFirst),
                Math.max(page, 0), PAGE_SIZE);

        int pages = (int) Math.max(1, (result.total() + PAGE_SIZE - 1) / PAGE_SIZE);
        int current = Math.min(Math.max(page, 0), pages - 1);

        String filters = queryString(
                "pg", selectedPg,
                "from", from == null ? null : from.toString(),
                "to", to == null ? null : to.toString(),
                "user", selectedUser,
                "action", selectedAction,
                "module", selectedModule,
                "order", newestFirst ? null : "oldest");

        Map<String, String> actionLabels = new LinkedHashMap<>();
        for (AuditAction a : AuditAction.values()) {
            actionLabels.put(a.getCode(), a.getLabel());
        }

        List<ActivityLog> rows = result.rows();
        model.addAttribute("rows", rows);
        model.addAttribute("total", result.total());
        model.addAttribute("page", current);
        model.addAttribute("pages", pages);
        model.addAttribute("prevHref", current > 0 ? "/activity?" + filters + "page=" + (current - 1) : null);
        model.addAttribute("nextHref", current < pages - 1 ? "/activity?" + filters + "page=" + (current + 1) : null);

        model.addAttribute("allowedPgs", allowed);
        model.addAttribute("people", query.people(allowedIds));
        model.addAttribute("actions", Arrays.asList(AuditAction.values()));
        model.addAttribute("modules", AuditAction.modules());
        model.addAttribute("actionLabels", actionLabels);

        model.addAttribute("selPg", selectedPg);
        model.addAttribute("selUser", selectedUser);
        model.addAttribute("selAction", selectedAction);
        model.addAttribute("selModule", selectedModule);
        model.addAttribute("selFrom", from);
        model.addAttribute("selTo", to);
        model.addAttribute("selOrder", newestFirst ? "newest" : "oldest");
        return "activity";
    }

    private Long parseLong(String value) {
        try {
            return value == null || value.isBlank() ? null : Long.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean isAction(String value) {
        return value != null && Arrays.stream(AuditAction.values()).anyMatch(a -> a.getCode().equals(value));
    }

    /** "a=1&b=2&" for the page links: only the filters that are set. */
    private String queryString(String... pairs) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] != null && !pairs[i + 1].isBlank()) {
                text.append(pairs[i]).append('=')
                        .append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8)).append('&');
            }
        }
        return text.toString();
    }
}