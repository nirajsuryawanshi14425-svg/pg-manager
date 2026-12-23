package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class SetupController {

    private final UserService userService;

    public SetupController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/setup")
    public String setupForm() {
        return userService.noUsers() ? "setup" : "redirect:/login";
    }

    @PostMapping("/setup")
    public String setup(@RequestParam String setupCode,
                        @RequestParam String fullName,
                        @RequestParam String email,
                        @RequestParam(required = false) String mobile,
                        @RequestParam String password,
                        @RequestParam String confirmPassword,
                        Model model,
                        RedirectAttributes redirectAttributes) {
        try {
            userService.createFirstOwner(setupCode, fullName, email, mobile, password, confirmPassword);
            redirectAttributes.addFlashAttribute("success", "Your account is ready. Please log in.");
            return "redirect:/login";
        } catch (IllegalArgumentException | IllegalStateException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("fullName", fullName);
            model.addAttribute("email", email);
            model.addAttribute("mobile", mobile);
            return "setup";
        }
    }

    @GetMapping("/recover")
    public String recoverForm(RedirectAttributes redirectAttributes) {
        if (!userService.recoveryEnabled()) {
            redirectAttributes.addFlashAttribute("error",
                    "Password recovery is turned off. Ask the owner who runs the server.");
            return "redirect:/login";
        }
        return "recover";
    }

    @PostMapping("/recover")
    public String recover(@RequestParam String setupCode,
                          @RequestParam String email,
                          @RequestParam String password,
                          @RequestParam String confirmPassword,
                          Model model,
                          RedirectAttributes redirectAttributes) {
        try {
            userService.recoverOwnerPassword(setupCode, email, password, confirmPassword);
            redirectAttributes.addFlashAttribute("success", "The password was changed. Please log in.");
            return "redirect:/login";
        } catch (IllegalArgumentException | IllegalStateException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("email", email);
            return "recover";
        }
    }
}