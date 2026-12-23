package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.config.Phones;
import com.pgmangement1.pg_manager.dto.ReceiptCard;
import com.pgmangement1.pg_manager.dto.ReceiptData;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.receipt.ReceiptPdf;
import com.pgmangement1.pg_manager.service.ReceiptPdfService;
import com.pgmangement1.pg_manager.service.TenantService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** PDF receipts, the "payment recorded" page and the receipt list of a tenant. Full paths on every method. */
@Controller
public class ReceiptPdfController {

    private static final int MAX_RECEIPTS = 40;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final ReceiptPdfService receiptPdfService;
    private final TenantService tenantService;

    public ReceiptPdfController(ReceiptPdfService receiptPdfService, TenantService tenantService) {
        this.receiptPdfService = receiptPdfService;
        this.tenantService = tenantService;
    }

    /** The PDF itself. inline = opens in the browser; download=true = saved as a file. */
    @GetMapping("/receipts/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean download) {
        try {
            ReceiptData data = receiptPdfService.load(id);
            byte[] pdf = ReceiptPdf.render(data);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(ContentDisposition.builder(download ? "attachment" : "inline")
                    .filename("Receipt-" + data.receiptNo() + ".pdf").build());
            headers.setCacheControl(CacheControl.noStore());
            return ResponseEntity.ok().headers(headers).body(pdf);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(e.getMessage().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Shown right after a payment is recorded (paid=true), or to open any receipts: /receipts/share?ids=5,6 */
    @GetMapping("/receipts/share")
    public String share(@RequestParam String ids,
                        @RequestParam(defaultValue = "false") boolean paid,
                        Model model, RedirectAttributes redirectAttributes) {
        List<Long> idList = parseIds(ids);
        if (idList.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "No receipt was selected");
            return "redirect:/rent";
        }
        try {
            model.addAttribute("cards", cards(idList));
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rent";
        }
        model.addAttribute("paid", paid);
        model.addAttribute("heading", paid ? "Payment recorded" : "Receipt");
        model.addAttribute("backHref", "/rent");
        model.addAttribute("backText", "Back to rent");
        return "receipt-list";
    }

    /** Every receipt of one tenant, newest first, so old receipts can be downloaded or sent again. */
    @GetMapping("/receipts/tenant/{id}")
    public String ofTenant(@PathVariable("id") Long tenantId, Model model, RedirectAttributes redirectAttributes) {
        try {
            Tenant tenant = tenantService.getTenant(tenantId);
            List<Long> ids = receiptPdfService.paymentIdsOfTenant(tenantId);
            model.addAttribute("cards", cards(ids.size() > MAX_RECEIPTS ? ids.subList(0, MAX_RECEIPTS) : ids));
            model.addAttribute("paid", false);
            model.addAttribute("heading", "Receipts of " + tenant.getName());
            model.addAttribute("backHref", "/tenants/" + tenantId);
            model.addAttribute("backText", "Back to profile");
            return "receipt-list";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants";
        }
    }

    // ---------- helpers ----------

    private List<ReceiptCard> cards(List<Long> ids) {
        List<ReceiptCard> cards = new ArrayList<>();
        for (Long id : ids) {
            cards.add(card(receiptPdfService.load(id)));
        }
        return cards;
    }

    private ReceiptCard card(ReceiptData d) {
        String month = d.rentMonth().format(MONTH);
        String amount = ReceiptPdf.inr(d.amount());
        String remaining = ReceiptPdf.inr(d.remaining());

        String text = "Hi " + d.tenantName() + ", we have received " + amount + " for " + month
                + " (Receipt No. " + d.receiptNo() + "). "
                + (d.fullyPaid() ? "Your rent for the month is fully paid. " : "Balance pending: " + remaining + ". ")
                + "Thank you. - " + d.pgName();

        String base = Phones.whatsapp(d.tenantPhone());
        String link = (base == null ? "https://wa.me/" : base)
                + "?text=" + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");

        String when = d.paidDate().format(DATE) + (d.recordedAt() == null ? "" : ", " + d.recordedAt().format(TIME));

        return new ReceiptCard(d.paymentId(), d.receiptNo(), d.tenantName(), month, amount, d.modeLabel(), when,
                remaining, d.fullyPaid(), d.statusLabel(),
                "/receipts/" + d.paymentId() + "/pdf",
                "/receipts/" + d.paymentId() + "/pdf?download=true",
                "Receipt-" + d.receiptNo() + ".pdf",
                link, text);
    }

    private List<Long> parseIds(String text) {
        List<Long> ids = new ArrayList<>();
        if (text == null) {
            return ids;
        }
        for (String part : text.split(",")) {
            try {
                Long id = Long.valueOf(part.trim());
                if (!ids.contains(id) && ids.size() < MAX_RECEIPTS) {
                    ids.add(id);
                }
            } catch (NumberFormatException e) {
                // ignored: a wrong piece is skipped
            }
        }
        return ids;
    }
}