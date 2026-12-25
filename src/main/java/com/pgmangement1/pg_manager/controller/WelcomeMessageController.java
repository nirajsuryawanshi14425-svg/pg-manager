package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.entity.ConfirmationStatus;
import com.pgmangement1.pg_manager.entity.WelcomeMessage;
import com.pgmangement1.pg_manager.entity.WelcomeSendStatus;
import com.pgmangement1.pg_manager.service.WelcomeMessageService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Welcome message for a tenant: preview and edit, open WhatsApp, and record what the manager learns. */
@Controller
@RequestMapping("/tenants/{id}")
public class WelcomeMessageController {

    private final WelcomeMessageService welcomeService;

    public WelcomeMessageController(WelcomeMessageService welcomeService) {
        this.welcomeService = welcomeService;
    }

    @GetMapping("/welcome")
    public String preview(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("draft", welcomeService.draft(id));
            return "welcome-message";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id;
        }
    }

    /** Saves the message as Prepared. Nothing is opened or sent. */
    @PostMapping("/welcome/save")
    public String save(@PathVariable Long id, @RequestParam String message, RedirectAttributes redirectAttributes) {
        try {
            welcomeService.prepare(id, message, false);
            redirectAttributes.addFlashAttribute("success", "Message saved as Prepared. It has not been sent.");
            return "redirect:/tenants/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/welcome";
        }
    }

    /** Saves the message and takes the manager to WhatsApp, where the manager still has to press Send. */
    @PostMapping("/welcome/open")
    public String saveAndOpen(@PathVariable Long id, @RequestParam String message,
                              RedirectAttributes redirectAttributes) {
        try {
            WelcomeMessage saved = welcomeService.prepare(id, message, true);
            return "redirect:" + welcomeService.whatsappUrl(saved);
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/welcome";
        }
    }

    @PostMapping("/welcome/{messageId}/open")
    public String open(@PathVariable Long id, @PathVariable Long messageId, RedirectAttributes redirectAttributes) {
        try {
            return "redirect:" + welcomeService.whatsappUrl(welcomeService.markOpened(id, messageId));
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id;
        }
    }

    @PostMapping("/welcome/{messageId}/status")
    public String sendStatus(@PathVariable Long id, @PathVariable Long messageId,
                             @RequestParam WelcomeSendStatus status, RedirectAttributes redirectAttributes) {
        try {
            welcomeService.setSendStatus(id, messageId, status);
            redirectAttributes.addFlashAttribute("success", "Recorded: " + status.getLabel());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tenants/" + id;
    }

    @PostMapping("/confirmation")
    public String confirmation(@PathVariable Long id, @RequestParam ConfirmationStatus status,
                               RedirectAttributes redirectAttributes) {
        try {
            welcomeService.setConfirmation(id, status);
            redirectAttributes.addFlashAttribute("success", "Confirmation: " + status.getLabel());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tenants/" + id;
    }
}
