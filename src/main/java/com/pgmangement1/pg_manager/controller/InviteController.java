package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.entity.Invitation;
import com.pgmangement1.pg_manager.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

@Controller
public class InviteController {

    private final UserService userService;

    public InviteController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/invite/{token}")
    public String form(@PathVariable String token, Model model) {
        fill(token, model);
        return "invite";
    }

    @PostMapping("/invite/{token}")
    public String accept(@PathVariable String token,
                         @RequestParam String password,
                         @RequestParam String confirmPassword,
                         Model model,
                         RedirectAttributes redirectAttributes) {
        try {
            userService.acceptInvitation(token, password, confirmPassword);
            redirectAttributes.addFlashAttribute("success", "Your password is set. Please log in.");
            return "redirect:/login";
        } catch (IllegalArgumentException | IllegalStateException e) {
            fill(token, model);
            model.addAttribute("error", e.getMessage());
            return "invite";
        }
    }

    private void fill(String token, Model model) {
        Optional<Invitation> invitation = userService.findValidInvitation(token);
        model.addAttribute("token", token);
        model.addAttribute("invalid", invitation.isEmpty());
        invitation.ifPresent(i -> {
            model.addAttribute("person", i.getUser());
            model.addAttribute("memberships", userService.membershipsOf(i.getUser().getId()));
        });
    }
}