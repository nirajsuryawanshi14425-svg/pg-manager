package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.dto.RoomView;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.ui.Model;
import com.pgmangement1.pg_manager.entity.Room;
import com.pgmangement1.pg_manager.service.RoomService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
@RequestMapping("/rooms")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @GetMapping
    public String list(Model model) {
        List<RoomView> views = roomService.getRoomViews();

        int totalBeds = views.stream()
                .filter(v -> v.getRoom().isActive())
                .mapToInt(v -> v.getRoom().getCapacity())
                .sum();
        long occupiedBeds = views.stream()
                .filter(v -> v.getRoom().isActive())
                .mapToLong(RoomView::getOccupied)
                .sum();
        long vacantBeds = views.stream()
                .filter(v -> v.getRoom().isActive())
                .mapToInt(RoomView::getVacant)
                .sum();

        model.addAttribute("roomViews", views);
        model.addAttribute("totalBeds", totalBeds);
        model.addAttribute("occupiedBeds", occupiedBeds);
        model.addAttribute("vacantBeds", vacantBeds);
        model.addAttribute("room", new Room());
        model.addAttribute("usedRoomIds", new java.util.HashSet<>(roomService.roomIdsInUse()));
        return "rooms";
    }

    @PostMapping
    public String save(@ModelAttribute Room room, RedirectAttributes redirectAttributes) {
        try {
            roomService.saveRoom(room);
            redirectAttributes.addFlashAttribute("success", "Room added");
        } catch (DataIntegrityViolationException e) {
            redirectAttributes.addFlashAttribute("error", "Room " + room.getRoomNumber() + " already exists");
        }
        return "redirect:/rooms";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            roomService.deleteRoom(id);
            redirectAttributes.addFlashAttribute("success", "Room deleted");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/rooms";
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            model.addAttribute("room", roomService.getRoom(id));
            return "room-edit";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rooms";
        }
    }

    @PostMapping("/{id}/edit")
    public String edit(@PathVariable Long id,
                       @RequestParam String roomNumber,
                       @RequestParam int capacity,
                       @RequestParam BigDecimal rentPerBed,
                       @RequestParam(defaultValue = "false") boolean active,
                       RedirectAttributes redirectAttributes) {
        try {
            roomService.updateRoom(id, roomNumber, capacity, rentPerBed, active);
            redirectAttributes.addFlashAttribute("success", "Room updated");
            return "redirect:/rooms";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/rooms/" + id + "/edit";
        }
    }
}