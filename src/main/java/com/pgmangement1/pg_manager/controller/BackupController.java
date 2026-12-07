package com.pgmangement1.pg_manager.controller;

import com.pgmangement1.pg_manager.service.BackupService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.file.Path;

@Controller
@RequestMapping("/backup")
public class BackupController {

    private final BackupService backupService;

    public BackupController(BackupService backupService) {
        this.backupService = backupService;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("backups", backupService.listBackups());
        model.addAttribute("backupDir", backupService.getBackupDir().toString());
        return "backup";
    }

    @PostMapping("/now")
    public String backupNow(RedirectAttributes redirectAttributes) {
        try {
            String name = backupService.backupNow();
            redirectAttributes.addFlashAttribute("success", "Backup created: " + name);
        } catch (IllegalStateException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/backup";
    }

    @GetMapping("/download")
    public ResponseEntity<Resource> download(@RequestParam String name) {
        try {
            Path file = backupService.resolveForDownload(name);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(new FileSystemResource(file));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }
}
