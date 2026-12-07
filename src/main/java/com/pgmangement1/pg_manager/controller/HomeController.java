package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.DashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.LocalDate;

@Controller
public class HomeController {

    private final DashboardService dashboardService;

    public HomeController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("d", dashboardService.build());
        model.addAttribute("today", LocalDate.now());
        return "dashboard";
    }
}
