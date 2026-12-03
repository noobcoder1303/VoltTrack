package com.volttrack.controller;

import com.volttrack.dto.Requests.EnergyRequest;
import com.volttrack.dto.Requests.StartSessionRequest;
import com.volttrack.entity.ChargingSession;
import com.volttrack.service.SessionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/sessions") @RequiredArgsConstructor
public class SessionController {
    private final SessionService service;

    @GetMapping public List<ChargingSession> list(@RequestParam(required = false) ChargingSession.Status status) { return service.list(status); }
    @GetMapping("/{id}") public ChargingSession get(@PathVariable Long id) { return service.get(id); }
    @PostMapping("/start") public ResponseEntity<ChargingSession> start(@Valid @RequestBody StartSessionRequest r, Authentication a) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.start(r.vehicleId(), r.stationId(), a.getName()));
    }
    @PostMapping("/{id}/simulate-energy") public ChargingSession simulate(@PathVariable Long id, @Valid @RequestBody EnergyRequest r, Authentication a) {
        return service.simulateEnergy(id, r.kwh(), a.getName());
    }
    @PostMapping("/{id}/stop") public ChargingSession stop(@PathVariable Long id, Authentication a) { return service.stop(id, a.getName()); }
}
