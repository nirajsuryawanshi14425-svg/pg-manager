package com.pgmangement1.pg_manager.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.pgmangement1.pg_manager.dto.DueView;
import com.pgmangement1.pg_manager.entity.Tenant;
import com.pgmangement1.pg_manager.service.RentRuleService;
import com.pgmangement1.pg_manager.service.RentService;
import com.pgmangement1.pg_manager.service.RoomService;
import com.pgmangement1.pg_manager.service.TenantService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

@Controller
@RequestMapping("/tenants")
public class TenantController {

    private static final Logger log = LoggerFactory.getLogger(TenantController.class);

    private final TenantService tenantService;
    private final RoomService roomService;
    private final RentService rentService;
    private final RentRuleService rentRuleService;

    public TenantController(TenantService tenantService,
                            RoomService roomService,
                            RentService rentService,
                            RentRuleService rentRuleService) {
        this.tenantService = tenantService;
        this.roomService = roomService;
        this.rentService = rentService;
        this.rentRuleService = rentRuleService;
    }

    @GetMapping
    public String list(Model model) {
        fillListPage(model);
        model.addAttribute("tenant", new Tenant());
        return "tenants";
    }

    @PostMapping
    public String save(@ModelAttribute Tenant tenant,
                       @RequestParam Long roomId,
                       @RequestParam String rentType,
                       Model model,
                       RedirectAttributes redirectAttributes) {
        try {
            tenantService.addTenant(tenant, roomId, rentType);
            try {
                // the new tenant's rent is created now; the scheduled job would also do it within 15 minutes
                rentService.generateDues();
            } catch (RuntimeException e) {
                log.warn("Rent could not be created right after adding a tenant; the scheduled job will retry", e);
            }
            redirectAttributes.addFlashAttribute("success",
                    "Tenant added. You can prepare the WhatsApp welcome message below, or skip it.");
            return "redirect:/tenants/" + tenant.getId() + "/welcome";
        } catch (IllegalArgumentException | IllegalStateException e) {
            // show the page again with the form still filled in and the popup open
            fillListPage(model);
            model.addAttribute("error", e.getMessage());
            model.addAttribute("openAddTenant", true);
            model.addAttribute("selectedRoomId", roomId);
            model.addAttribute("selectedRentType", rentType);
            return "tenants";
        }
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            Tenant tenant = tenantService.getTenant(id);
            if (tenant.getLeaveDate() != null) {
                redirectAttributes.addFlashAttribute("error", "This tenant has moved out and cannot be edited");
                return "redirect:/tenants";
            }
            model.addAttribute("tenant", tenant);
            model.addAttribute("roomViews", roomService.getRoomViews());
            return "tenant-edit";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants";
        }
    }

    @PostMapping("/{id}/edit")
    public String edit(@PathVariable Long id,
                       @RequestParam String name,
                       @RequestParam String phone,
                       @RequestParam(required = false) String guardianName,
                       @RequestParam(required = false) String guardianPhone,
                       @RequestParam(required = false) String idProofNumber,
                       @RequestParam BigDecimal monthlyRent,
                       @RequestParam(required = false) BigDecimal depositAmount,
                       @RequestParam(defaultValue = "false") boolean applyToUnpaid,
                       RedirectAttributes redirectAttributes) {
        try {
            tenantService.updateTenant(id, name, phone, guardianName, guardianPhone, idProofNumber,
                    monthlyRent, depositAmount, applyToUnpaid);
            redirectAttributes.addFlashAttribute("success", "Tenant updated");
            return "redirect:/tenants/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/edit";
        }
    }

    @PostMapping("/{id}/joining-date")
    public String correctJoiningDate(@PathVariable Long id,
                                     @RequestParam @DateTimeFormat(
                                             iso = DateTimeFormat.ISO.DATE)
                                     LocalDate joinDate,
                                     RedirectAttributes redirectAttributes) {
        try {
            java.util.List<String> warnings = tenantService.correctJoiningDate(id, joinDate);
            redirectAttributes.addFlashAttribute("success", "Joining date corrected");
            if (!warnings.isEmpty()) {
                redirectAttributes.addFlashAttribute("warnings", warnings);
            }
            return "redirect:/tenants/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/edit";
        }
    }

    @PostMapping("/{id}/transfer")
    public String transfer(@PathVariable Long id, @RequestParam Long roomId, RedirectAttributes redirectAttributes) {
        try {
            tenantService.transferTenant(id, roomId);
            redirectAttributes.addFlashAttribute("success", "The tenant was moved to the new room");
            return "redirect:/tenants/" + id;
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/edit";
        }
    }

    @GetMapping("/{id}/moveout")
    public String moveOutForm(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            Tenant tenant = tenantService.getTenant(id);
            if (tenant.getLeaveDate() != null) {
                redirectAttributes.addFlashAttribute("error", "This tenant has already moved out");
                return "redirect:/tenants";
            }

            // all rent up to this month is created first, even if it is not due yet, so nothing owed is missed
            rentService.generateAllDue();
            BigDecimal pendingTotal = rentService.getPendingViews().stream()
                    .filter(v -> v.getDue().getTenant().getId().equals(id))
                    .map(DueView::getPending)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal deposit = tenant.getDepositAmount() == null ? BigDecimal.ZERO : tenant.getDepositAmount();

            model.addAttribute("tenant", tenant);
            model.addAttribute("pendingTotal", pendingTotal);
            model.addAttribute("deposit", deposit);
            model.addAttribute("today", LocalDate.now());
            return "moveout";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants";
        }
    }

    @PostMapping("/{id}/moveout")
    public String moveOut(@PathVariable Long id,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate leaveDate,
                          @RequestParam(required = false) BigDecimal deduction,
                          @RequestParam(required = false) String deductionReason,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate refundDate,
                          RedirectAttributes redirectAttributes) {
        try {
            rentService.generateAllDue();
            BigDecimal refund = tenantService.moveOut(id, leaveDate, deduction, deductionReason, refundDate);
            redirectAttributes.addFlashAttribute("success", "Tenant moved out. Deposit refund: Rs " + refund);
            return "redirect:/tenants";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/tenants/" + id + "/moveout";
        }
    }

    private void fillListPage(Model model) {
        model.addAttribute("tenants", tenantService.getCurrentTenants());
        model.addAttribute("pastTenants", tenantService.getPastTenants());
        model.addAttribute("roomViews", roomService.getRoomViews());
        model.addAttribute("pgRule", rentRuleService.currentRule());
    }
}