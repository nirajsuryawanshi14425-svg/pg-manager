package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.PgService;
import com.pgmangement1.pg_manager.service.RentRuleService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/settings/rent")
public class RentSettingsController {

    private final RentRuleService ruleService;
    private final PgService pgService;

    public RentSettingsController(RentRuleService ruleService, PgService pgService) {
        this.ruleService = ruleService;
        this.pgService = pgService;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("pg", pgService.current());
        model.addAttribute("rule", ruleService.currentRule());
        return "rent-settings";
    }

    @PostMapping
    public String save(@RequestParam String firstMonthPolicy, RedirectAttributes redirectAttributes) {
        try {
            boolean changed = ruleService.change(firstMonthPolicy);
            if (changed) {
                redirectAttributes.addFlashAttribute("success",
                        "Saved. Tenants added from now on get this choice for their first month. "
                                + "Tenants already added keep what they had.");
            } else {
                redirectAttributes.addFlashAttribute("success", "Nothing was changed.");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/settings/rent";
    }
}