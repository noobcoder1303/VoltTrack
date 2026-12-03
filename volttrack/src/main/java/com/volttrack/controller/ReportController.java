package com.volttrack.controller;

import com.volttrack.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController @RequestMapping("/api/reports") @RequiredArgsConstructor
public class ReportController {
    private final ReportService service;
    private static final String D = "yyyy-MM-dd";

    @GetMapping("/revenue") public Map<String, Object> revenue(@RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate to, @RequestParam(required = false) Long stationId) { return service.revenue(from, to, stationId); }
    @GetMapping("/energy") public Map<String, Object> energy(@RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate to, @RequestParam(required = false) Long stationId) { return service.energy(from, to, stationId); }
    @GetMapping("/utilization") public List<Map<String, Object>> utilization(@RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate to, @RequestParam(required = false) Long stationId) { return service.utilization(from, to, stationId); }
    @GetMapping("/export") public ResponseEntity<String> export(@RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = D) LocalDate to, @RequestParam(required = false) Long stationId) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=volttrack-sessions.csv")
                .contentType(MediaType.parseMediaType("text/csv")).body(service.exportCsv(from, to, stationId));
    }
}
