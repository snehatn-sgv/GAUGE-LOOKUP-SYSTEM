package com.bliss.gauge.controller;

import com.bliss.gauge.dto.ApiStatus;
import com.bliss.gauge.dto.GaugeRecord;
import com.bliss.gauge.service.GaugeSearchService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/gauges")
public class GaugeController {
    private final GaugeSearchService gaugeSearchService;

    public GaugeController(GaugeSearchService gaugeSearchService) {
        this.gaugeSearchService = gaugeSearchService;
    }

    @GetMapping("/search")
    public ResponseEntity<List<GaugeRecord>> search(
            @RequestParam String type,
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String description
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(gaugeSearchService.search(type, id, description));
    }

    @GetMapping("/sheets")
    public ResponseEntity<List<String>> sheets() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(gaugeSearchService.sheetNames());
    }

    @GetMapping("/status")
    public ResponseEntity<ApiStatus> status() {
        GaugeSearchService.WorkbookStatus status = gaugeSearchService.workbookStatus();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ApiStatus(
                        status.available(),
                        status.available() ? "Workbook is available." : "Workbook is missing or unreadable.",
                        status.workbookName(),
                        status.lastModified()
                ));
    }

    @GetMapping(value = "/certificate", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<Resource> certificate(@RequestParam String type, @RequestParam String id) {
        Path certificate = gaugeSearchService.certificate(type, id);
        Resource resource = new FileSystemResource(certificate);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(certificate.getFileName().toString()).build().toString())
                .body(resource);
    }
}
