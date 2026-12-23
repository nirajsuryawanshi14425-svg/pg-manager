package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.config.Fmt;
import com.pgmangement1.pg_manager.dto.TenantRentView;
import com.pgmangement1.pg_manager.service.ReceiptPdfService;
import com.pgmangement1.pg_manager.service.RentService;
import com.pgmangement1.pg_manager.service.TenantRentService;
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
import java.util.stream.Collectors;

@Controller
@RequestMapping("/rent")
public class RentController {

    private final RentService rentService;
    private final TenantRentService tenantRentService;
    private final ReceiptPdfService receiptService;
    private final Fmt fmt;

    public RentController(RentService rentService, TenantRentService tenantRentService,
                          ReceiptPdfService receiptPdfService, Fmt fmt) {
        this.rentService = rentService;
        this.tenantRentService = tenantRentService;
        this.receiptService = receiptPdfService;
        this.fmt = fmt;
    }

    @GetMapping
    public String list(Model model) {
        rentService.generateDues();

        List<TenantRentView> groups = tenantRentService.pendingByTenant();
        BigDecimal totalPending = groups.stream()
                .map(TenantRentView::getTotalOutstanding)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        model.addAttribute("groups", groups);
        model.addAttribute("totalPending", totalPending);
        model.addAttribute("tenantsPending", groups.size());
        model.addAttribute("payments", rentService.getRecentPayments());
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("exportMonth", YearMonth.now().toString());
        return "rent";
    }

    /** Pays ONE month, then shows its receipt. */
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

            Long receiptId = receiptService.latestPaymentId(dueId);
            return receiptId == null ? "redirect:/rent" : "redirect:/receipts/share?paid=true&ids=" + receiptId;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rent";
        }
    }

    /** Pays a tenant's rent (everything outstanding, or a part, oldest month first), then shows the receipts. */
    @PostMapping("/pay-tenant")
    public String payTenant(@RequestParam Long tenantId,
                            @RequestParam(required = false) BigDecimal amount,
                            @RequestParam(required = false)
                            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
                            @RequestParam String paymentMode,
                            @RequestParam(required = false) String referenceNo,
                            RedirectAttributes redirectAttributes) {
        try {
            TenantRentService.GroupPayment result =
                    tenantRentService.payTenant(tenantId, amount, paidDate, paymentMode, referenceNo);

            StringBuilder text = new StringBuilder("Recorded ").append(fmt.money(result.paid()))
                    .append(" from ").append(result.tenantName());
            if (result.months() > 1) {
                text.append(", spread over ").append(result.months()).append(" months (oldest first)");
            }
            if (result.remaining().signum() > 0) {
                text.append(". ").append(fmt.money(result.remaining())).append(" is still pending");
            }
            redirectAttributes.addFlashAttribute("success", text.toString());

            if (result.paymentIds().isEmpty()) {
                return "redirect:/rent";
            }
            String ids = result.paymentIds().stream().map(String::valueOf).collect(Collectors.joining(","));
            return "redirect:/receipts/share?paid=true&ids=" + ids;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rent";
        }
    }
}