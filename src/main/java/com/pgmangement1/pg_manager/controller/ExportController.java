package com.pgmangement1.pg_manager.controller;


import com.pgmangement1.pg_manager.service.ExportService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
@RestController("/export")
public class ExportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    @GetMapping("/export/tenants")
    public ResponseEntity<byte[]> tenants() {
        return send(exportService.tenants());
    }

    @GetMapping("/export/all")
    public ResponseEntity<byte[]> everything() {
        return send(exportService.everything());
    }

    @GetMapping("/export/rent")
    public ResponseEntity<byte[]> rent(@RequestParam(required = false) String month,
                                       @RequestParam(defaultValue = "false") boolean pending) {
        return send(exportService.rent(month, pending));
    }

    @GetMapping("/export/tenant/{id}")
    public ResponseEntity<byte[]> tenant(@PathVariable Long id) {
        return send(exportService.tenant(id));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN).body(e.getMessage());
    }

    private ResponseEntity<byte[]> send(ExportService.ExportFile file) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(XLSX)
                .contentLength(file.content().length)
                .body(file.content());
    }
}