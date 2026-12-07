package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.config.AuthInterceptor;
import com.pgmangement1.pg_manager.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class LoginController {

    private final AuthService authService;

    public LoginController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/login")
    public String form(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && Boolean.TRUE.equals(session.getAttribute(AuthInterceptor.SESSION_KEY))) {
            return "redirect:/";
        }
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String pin, HttpServletRequest request, Model model) {
        AuthService.LoginResult result = authService.login(request.getRemoteAddr(), pin);

        if (result.success()) {
            HttpSession old = request.getSession(false);
            if (old != null) {
                old.invalidate();
            }
            request.getSession(true).setAttribute(AuthInterceptor.SESSION_KEY, Boolean.TRUE);
            return "redirect:/";
        }

        if (result.lockedSeconds() > 0) {
            long minutes = (result.lockedSeconds() + 59) / 60;
            model.addAttribute("error", "Too many wrong attempts. Try again in " + minutes + " minute(s).");
        } else {
            model.addAttribute("error", "Wrong PIN");
        }
        return "login";
    }

    @PostMapping("/logout")
    public String logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return "redirect:/login";
    }
}