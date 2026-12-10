package com.pgmangement1.pg_manager.controller;


import com.pgmangement1.pg_manager.service.RentService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

@Controller
public class RentCorrectionController {

    private final RentService rentService;

    public RentCorrectionController(RentService rentService) {
        this.rentService = rentService;
    }

    @PostMapping("/dues/update")
    public String updateDue(@RequestParam Long dueId,
                            @RequestParam Long tenantId,
                            @RequestParam BigDecimal amount,
                            @RequestParam(required = false)
                            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate,
                            RedirectAttributes redirectAttributes) {
        try {
            rentService.updateDue(dueId, amount, dueDate);
            redirectAttributes.addFlashAttribute("success", "Rent record updated");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tenants/" + tenantId;
    }

    @PostMapping("/payments/update")
    public String updatePayment(@RequestParam Long paymentId,
                                @RequestParam Long tenantId,
                                @RequestParam BigDecimal amount,
                                @RequestParam(required = false)
                                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
                                @RequestParam String paymentMode,
                                @RequestParam(required = false) String referenceNo,
                                RedirectAttributes redirectAttributes) {
        try {
            rentService.updatePayment(paymentId, amount, paidDate, paymentMode, referenceNo);
            redirectAttributes.addFlashAttribute("success", "Payment updated");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tenants/" + tenantId;
    }

    @PostMapping("/payments/delete")
    public String deletePayment(@RequestParam Long paymentId,
                                @RequestParam Long tenantId,
                                RedirectAttributes redirectAttributes) {
        try {
            rentService.deletePayment(paymentId);
            redirectAttributes.addFlashAttribute("success", "Payment deleted");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/tenants/" + tenantId;
    }
}

