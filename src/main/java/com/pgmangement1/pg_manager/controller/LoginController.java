package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.security.CurrentUser;
import com.pgmangement1.pg_manager.service.UserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class LoginController {

    private final UserService userService;

    public LoginController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/login")
    public String login(@RequestParam(required = false) String error,
                        @RequestParam(required = false) String logout,
                        Model model) {
        if (userService.noUsers()) {
            return "redirect:/setup";
        }
        if (CurrentUser.idOrNull() != null) {
            return "redirect:/";
        }

        if ("locked".equals(error)) {
            model.addAttribute("error", "Too many wrong attempts. Please wait 5 minutes and try again.");
        } else if ("invited".equals(error)) {
            model.addAttribute("error",
                    "This account is not active yet. Open the invitation link you were sent to set a password.");
        } else if (error != null) {
            model.addAttribute("error", "Wrong email or password");
        }
        model.addAttribute("recoveryEnabled", userService.recoveryEnabled());
        if (logout != null) {
            model.addAttribute("success", "You have been logged out");
        }
        return "login";
    }
}