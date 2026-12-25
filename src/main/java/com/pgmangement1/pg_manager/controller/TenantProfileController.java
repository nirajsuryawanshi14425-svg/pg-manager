package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.entity.ConfirmationStatus;
import com.pgmangement1.pg_manager.service.ProfileService;
import com.pgmangement1.pg_manager.service.WelcomeMessageService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TenantProfileController {

    private final ProfileService profileService;
    private final WelcomeMessageService welcomeService;

    public TenantProfileController(ProfileService profileService, WelcomeMessageService welcomeService) {
        this.profileService = profileService;
        this.welcomeService = welcomeService;
    }

    @GetMapping("/tenants/{id}")
    public String profile(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("pr", profileService.build(id));
            model.addAttribute("welcomeRows", welcomeService.historyRows(id));
            model.addAttribute("confirmationOptions", ConfirmationStatus.values());
            return "tenant-profile";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants";
        }
    }
}

