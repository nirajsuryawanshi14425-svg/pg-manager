package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.DashboardService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;

@Controller
public class HomeController {

    private final DashboardService dashboardService;

    public HomeController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/")
    public String home(@RequestParam(required = false) String month, Model model) {
        model.addAttribute("d", dashboardService.build(parseMonth(month)));
        model.addAttribute("today", LocalDate.now());
        return "dashboard";
    }

    /** The month chosen in the selector (like 2027-01). Missing or wrong values mean the current month. */
    private YearMonth parseMonth(String text) {
        YearMonth current = YearMonth.now();
        if (text == null || text.isBlank()) {
            return current;
        }
        try {
            YearMonth chosen = YearMonth.parse(text.trim());
            if (chosen.isBefore(current.minusYears(10)) || chosen.isAfter(current.plusYears(5))) {
                return current;
            }
            return chosen;
        } catch (DateTimeException e) {
            return current;
        }
    }
}