package com.volttrack.controller;

import com.volttrack.dto.Requests.TariffRequest;
import com.volttrack.entity.Tariff;
import com.volttrack.service.TariffService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController @RequestMapping("/api/tariffs") @RequiredArgsConstructor
public class TariffController {
    private final TariffService service;
    @GetMapping("/current") public Map<String, Object> current() { return service.current(); }
    @GetMapping("/history") public List<Tariff> history() { return service.history(); }
    @PutMapping("/current") public Tariff update(@Valid @RequestBody TariffRequest r, Authentication a) { return service.update(r, a.getName()); }
}
