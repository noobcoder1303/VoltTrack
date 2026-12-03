package com.volttrack.controller;

import com.volttrack.dto.Requests.VehicleRequest;
import com.volttrack.entity.ChargingSession;
import com.volttrack.entity.Station;
import com.volttrack.entity.Vehicle;
import com.volttrack.service.SessionService;
import com.volttrack.service.VehicleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/vehicles") @RequiredArgsConstructor
public class VehicleController {
    private final VehicleService service;
    private final SessionService sessions;

    @GetMapping public List<Vehicle> list(@RequestParam(required = false) String q, @RequestParam(required = false) Station.Connector connector) { return service.search(q, connector); }
    @GetMapping("/{id}") public Vehicle get(@PathVariable Long id) { return service.get(id); }
    @GetMapping("/{id}/sessions") public List<ChargingSession> history(@PathVariable Long id) { return sessions.forVehicle(id); }
    @PostMapping public ResponseEntity<Vehicle> create(@Valid @RequestBody VehicleRequest r, Authentication a) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(r, a.getName()));
    }
    @PutMapping("/{id}") public Vehicle update(@PathVariable Long id, @Valid @RequestBody VehicleRequest r, Authentication a) { return service.update(id, r, a.getName()); }
    @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable Long id, Authentication a) { service.delete(id, a.getName()); return ResponseEntity.noContent().build(); }
}
