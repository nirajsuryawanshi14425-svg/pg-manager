package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.ReceiptService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ReceiptController {

    private final ReceiptService receiptService;
    private final String pgName;
    private final String pgAddress;
    private final String pgPhone;

    public ReceiptController(ReceiptService receiptService,
                             @Value("${app.pg-name:My PG}") String pgName,
                             @Value("${app.pg-address:}") String pgAddress,
                             @Value("${app.pg-phone:}") String pgPhone) {
        this.receiptService = receiptService;
        this.pgName = pgName;
        this.pgAddress = pgAddress;
        this.pgPhone = pgPhone;
    }

    @GetMapping("/receipts/{id}")
    public String receipt(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("r", receiptService.getReceipt(id));
            model.addAttribute("pgName", pgName);
            model.addAttribute("pgAddress", pgAddress);
            model.addAttribute("pgPhone", pgPhone);
            return "receipt";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rent";
        }
    }
}