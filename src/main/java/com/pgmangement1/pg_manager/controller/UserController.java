package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.security.Role;
import com.pgmangement1.pg_manager.service.PgService;
import com.pgmangement1.pg_manager.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

@Controller
@RequestMapping("/users")
public class UserController {

    private final UserService userService;
    private final PgService pgService;

    public UserController(UserService userService, PgService pgService) {
        this.userService = userService;
        this.pgService = pgService;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("pg", pgService.current());
        model.addAttribute("members", userService.members());
        model.addAttribute("assignableRoles",
                Arrays.stream(Role.values()).filter(Role::isAssignable).toList());
        return "users";
    }

    @PostMapping("/invite")
    public String invite(@RequestParam String fullName,
                         @RequestParam String email,
                         @RequestParam(required = false) String mobile,
                         @RequestParam(required = false) String designation,
                         @RequestParam String role,
                         RedirectAttributes redirectAttributes) {
        try {
            UserService.InviteResult result =
                    userService.invite(fullName, email, mobile, designation, Role.valueOf(role));
            if (result.token() == null) {
                redirectAttributes.addFlashAttribute("success", result.user().getFullName()
                        + " already has an account. They are now a " + result.role().getLabel()
                        + " here and can switch to this PG after logging in.");
            } else {
                shareLink(redirectAttributes, result);
                redirectAttributes.addFlashAttribute("success", "Invitation created. Send the link below.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }

    @PostMapping("/{id}/invite-link")
    public String newLink(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            UserService.InviteResult result = userService.newInviteLink(id);
            shareLink(redirectAttributes, result);
            redirectAttributes.addFlashAttribute("success", "New link created. Send it below.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }

    @PostMapping("/{id}/role")
    public String changeRole(@PathVariable Long id, @RequestParam String role, RedirectAttributes redirectAttributes) {
        try {
            userService.changeRole(id, Role.valueOf(role));
            redirectAttributes.addFlashAttribute("success", "Role changed");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }

    @PostMapping("/{id}/remove")
    public String remove(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            userService.removeMember(id);
            redirectAttributes.addFlashAttribute("success", "The person was removed from this PG");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }

    /** Puts the one-time link, and a ready WhatsApp message with it, on the next page. */
    private void shareLink(RedirectAttributes redirectAttributes, UserService.InviteResult result) {
        Pg pg = pgService.current();
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        String link = base + "/invite/" + result.token();

        String text = "Hi " + result.user().getFullName() + ", you have been invited to " + pg.getName()
                + " as " + result.role().getLabel() + ". Open this link to set your password "
                + "(it works once and is valid for 7 days): " + link;
        String whatsapp = Phones.whatsapp(result.user().getMobile());
        String target = (whatsapp != null ? whatsapp : "https://wa.me/")
                + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");

        redirectAttributes.addFlashAttribute("inviteLink", link);
        redirectAttributes.addFlashAttribute("inviteName", result.user().getFullName());
        redirectAttributes.addFlashAttribute("inviteWhatsapp", target);
    }
}