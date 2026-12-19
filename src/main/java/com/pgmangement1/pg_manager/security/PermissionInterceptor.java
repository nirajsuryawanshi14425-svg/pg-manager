package com.pgmangement1.pg_manager.security;

import com.pgmangement1.pg_manager.service.PgService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/** Checks the signed-in person's role against the permission rules before any page or action runs. */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    private final AccessService access;
    private final PgService pgService;

    public PermissionInterceptor(AccessService access, PgService pgService) {
        this.access = access;
        this.pgService = pgService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!(handler instanceof HandlerMethod) || CurrentUser.idOrNull() == null) {
            return true;
        }

        String pattern = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String method = "HEAD".equals(request.getMethod()) ? "GET" : request.getMethod();
        String context = request.getContextPath();

        // a person who belongs to no PG can only see the "no access" page
        if (!pgService.hasAccess()) {
            if ("/no-access".equals(pattern) || "/access-denied".equals(pattern)) {
                return true;
            }
            response.sendRedirect(context + "/no-access");
            return false;
        }

        PermissionRules.Rule rule = pattern == null ? null : PermissionRules.find(method, pattern);
        if (rule != null && (rule.permission() == null || access.can(rule.permission()))) {
            return true;
        }

        // someone who may not see the dashboard is sent to the first page they may see
        if ("/".equals(pattern) && "GET".equals(method)) {
            String page = access.firstAllowedPage();
            if (!"/".equals(page)) {
                response.sendRedirect(context + page);
                return false;
            }
        }

        response.sendRedirect(context + "/access-denied");
        return false;
    }
}