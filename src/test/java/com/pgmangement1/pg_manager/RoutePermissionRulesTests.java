package com.pgmangement1.pg_manager;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pgmangement1.pg_manager.security.PermissionRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The permission interceptor matches a request by its exact mapping text (for example /receipts/tenant/{id}).
 * A route whose text differs from the rule, even only in the variable name, is refused for every user.
 */
@SpringBootTest
class RoutePermissionRulesTests {

    /** Public pages: SecurityConfig lets everybody reach them, so they have no permission rule. */
    private static final List<String> PUBLIC_PREFIXES = List.of("/login", "/setup", "/recover", "/invite/", "/error");

    @Autowired
    private ApplicationContext context;

    @Test
    void everyRouteOfTheApplicationHasAPermissionRule() {
        Set<String> missing = new TreeSet<>();
        for (String route : appRoutes()) {
            String method = route.substring(0, route.indexOf(' '));
            String pattern = route.substring(route.indexOf(' ') + 1);
            if (PUBLIC_PREFIXES.stream().anyMatch(pattern::startsWith)) {
                continue;
            }
            if (PermissionRules.find(method, pattern) == null) {
                missing.add(route);
            }
        }
        assertTrue(missing.isEmpty(), "These routes have no entry in PermissionRules and would be denied to everyone: " + missing);
    }

    @Test
    void everyPermissionRuleBelongsToARealRoute() {
        Set<String> routes = appRoutes();
        Set<String> stale = new TreeSet<>();
        for (PermissionRules.Rule rule : PermissionRules.all()) {
            if (!routes.contains(rule.method() + " " + rule.pattern())) {
                stale.add(rule.method() + " " + rule.pattern());
            }
        }
        assertTrue(stale.isEmpty(), "These rules match no controller route: " + stale);
    }

    /** "METHOD /pattern" for every route of this application's own controllers. */
    private Set<String> appRoutes() {
        Set<String> routes = new TreeSet<>();
        context.getBeansOfType(RequestMappingHandlerMapping.class).values().forEach(handlerMapping ->
                handlerMapping.getHandlerMethods().forEach((RequestMappingInfo info, HandlerMethod handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("com.pgmangement1")) {
                return; // Spring Boot's own /error handler
            }
            assertTrue(info.getPathPatternsCondition() != null, "Expected path-pattern mappings");
            List<String> methods = new ArrayList<>();
            info.getMethodsCondition().getMethods().forEach(m -> methods.add(m.name()));
            if (methods.isEmpty()) {
                methods.addAll(List.of("GET", "POST")); // a mapping without a verb answers both
            }
            for (var pattern : info.getPathPatternsCondition().getPatterns()) {
                for (String method : methods) {
                    routes.add(method + " " + pattern.getPatternString());
                }
            }
        }));
        return routes;
    }
}
