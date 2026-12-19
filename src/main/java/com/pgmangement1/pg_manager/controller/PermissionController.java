package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.security.Permission;
import com.pgmangement1.pg_manager.security.Role;
import com.pgmangement1.pg_manager.service.PgService;
import com.pgmangement1.pg_manager.service.RolePermissionService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;

@Controller
@RequestMapping("/users/permissions")
public class PermissionController {

    private final RolePermissionService permissionService;
    private final PgService pgService;

    public PermissionController(RolePermissionService permissionService, PgService pgService) {
        this.permissionService = permissionService;
        this.pgService = pgService;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("pg", pgService.current());
        model.addAttribute("roles", Arrays.stream(Role.values()).filter(Role::isAssignable).toList());
        model.addAttribute("permissions", Arrays.stream(Permission.values()).filter(Permission::isGrantable).toList());
        model.addAttribute("matrix", permissionService.matrix(pgService.currentId()));
        return "permissions";
    }

    @PostMapping
    public String save(@RequestParam(required = false) List<String> grants, RedirectAttributes redirectAttributes) {
        try {
            permissionService.update(pgService.currentId(), grants);
            redirectAttributes.addFlashAttribute("success", "Permissions saved");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users/permissions";
    }
}