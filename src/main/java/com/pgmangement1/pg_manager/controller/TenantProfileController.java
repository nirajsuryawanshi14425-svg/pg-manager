package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.ProfileService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TenantProfileController {

    private final ProfileService profileService;

    public TenantProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/tenants/{id}")
    public String profile(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("pr", profileService.build(id));
            return "tenant-profile";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants";
        }
    }
}

