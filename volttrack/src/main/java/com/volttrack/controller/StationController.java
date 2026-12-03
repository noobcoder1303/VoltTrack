package com.volttrack.controller;

import com.volttrack.dto.Requests.StationRequest;
import com.volttrack.entity.Station;
import com.volttrack.service.StationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/stations") @RequiredArgsConstructor
public class StationController {
    private final StationService service;

    @GetMapping public List<Station> list(@RequestParam(required = false) String q, @RequestParam(required = false) Station.Status status,
                                          @RequestParam(required = false) String location) { return service.search(q, status, location); }
    @GetMapping("/{id}") public Station get(@PathVariable Long id) { return service.get(id); }
    @PostMapping public ResponseEntity<Station> create(@Valid @RequestBody StationRequest r, Authentication a) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(r, a.getName()));
    }
    @PutMapping("/{id}") public Station update(@PathVariable Long id, @Valid @RequestBody StationRequest r, Authentication a) { return service.update(id, r, a.getName()); }
    @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable Long id, Authentication a) { service.delete(id, a.getName()); return ResponseEntity.noContent().build(); }
}
