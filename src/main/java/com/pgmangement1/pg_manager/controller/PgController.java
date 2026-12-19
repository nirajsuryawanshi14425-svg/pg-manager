package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.entity.Pg;
import com.pgmangement1.pg_manager.security.AccessService;
import com.pgmangement1.pg_manager.security.Permission;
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
@RequestMapping("/pgs")
public class PgController {

    private final PgService pgService;
    private final RentRuleService rentRuleService;
    private final AccessService access;

    public PgController(PgService pgService, RentRuleService rentRuleService, AccessService access) {
        this.pgService = pgService;
        this.rentRuleService = rentRuleService;
        this.access = access;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("summaries", pgService.summaries());
        model.addAttribute("currentPgId", pgService.currentId());
        return "pgs";
    }

    @PostMapping
    public String create(@RequestParam String name,
                         @RequestParam(required = false) String address,
                         @RequestParam(required = false) String phone,
                         RedirectAttributes redirectAttributes) {
        try {
            Pg pg = pgService.create(name, address, phone);
            rentRuleService.ensureBaseRule(pg);
            pgService.switchTo(pg.getId());
            redirectAttributes.addFlashAttribute("success",
                    pg.getName() + " was added and you are now managing it. Add its rooms next, and set its rent due day in Rent settings.");
            return "redirect:/rooms";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/pgs";
        }
    }

    @PostMapping("/update")
    public String update(@RequestParam Long pgId,
                         @RequestParam String name,
                         @RequestParam(required = false) String address,
                         @RequestParam(required = false) String phone,
                         RedirectAttributes redirectAttributes) {
        try {
            if (!access.canIn(pgId, Permission.MANAGE_PG)) {
                throw new IllegalStateException("You do not have permission to edit this PG");
            }
            pgService.update(pgId, name, address, phone);
            redirectAttributes.addFlashAttribute("success", "PG details updated");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/pgs";
    }

    @PostMapping("/switch")
    public String switchPg(@RequestParam Long pgId, RedirectAttributes redirectAttributes) {
        try {
            pgService.switchTo(pgId);
            redirectAttributes.addFlashAttribute("success", "Now managing " + pgService.current().getName());
            return "redirect:/";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/pgs";
        }
    }
}