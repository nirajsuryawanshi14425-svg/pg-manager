package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.service.RentService;
import org.hibernate.Remove;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Controller
@RequestMapping("/rent")
public class RentController {

    private final RentService rentService;

    public RentController(RentService rentService) {
        this.rentService = rentService;
    }

    @GetMapping
    public String list(Model model) {
        rentService.generateDues();

        List<DueView> dues = rentService.getPendingViews();

        BigDecimal totalPending = dues.stream()
                .map(DueView::getPending)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long tenantsPending = dues.stream()
                .map(v -> v.getDue().getTenant().getId())
                .distinct()
                .count();

        model.addAttribute("dues", dues);
        model.addAttribute("totalPending", totalPending);
        model.addAttribute("tenantsPending", tenantsPending);
        model.addAttribute("payments", rentService.getRecentPayments());
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("exportMonth", YearMonth.now().toString());
        return "rent";
    }

    @PostMapping("/pay")
    public String pay(@RequestParam Long dueId,
                      @RequestParam BigDecimal amount,
                      @RequestParam(required = false)
                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
                      @RequestParam String paymentMode,
                      @RequestParam(required = false) String referenceNo,
                      @RequestParam(defaultValue = "false") boolean allowSimilar,
                      RedirectAttributes redirectAttributes) {
        try {
            rentService.addPayment(dueId, amount, paidDate, paymentMode, referenceNo, allowSimilar);
            redirectAttributes.addFlashAttribute("success", "Payment recorded");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/rent";
    }
}