package com.volttrack.service;

import com.volttrack.dto.Requests.VehicleRequest;
import com.volttrack.entity.Station;
import com.volttrack.entity.Vehicle;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.SessionRepository;
import com.volttrack.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service @RequiredArgsConstructor
public class VehicleService {
    private final VehicleRepository repo;
    private final SessionRepository sessions;
    private final ActivityService activity;

    public List<Vehicle> search(String q, Station.Connector connector) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        return repo.findAllByOrderByRegistrationNumberAsc().stream()
                .filter(v -> needle.isEmpty() || (v.getRegistrationNumber() + " " + v.getModel() + " " + v.getOwnerName()).toLowerCase().contains(needle))
                .filter(v -> connector == null || v.getConnectorType() == connector)
                .toList();
    }
    public Vehicle get(Long id) { return repo.findById(id).orElseThrow(() -> ApiException.notFound("Vehicle " + id)); }

    @Transactional
    public Vehicle create(VehicleRequest r, String user) {
        String reg = normalize(r.registrationNumber());
        if (repo.existsByRegistrationNumberIgnoreCase(reg)) throw ApiException.conflict("Vehicle " + reg + " is already registered");
        Vehicle v = new Vehicle();
        v.setRegistrationNumber(reg);
        apply(v, r);
        v = repo.save(v);
        activity.log("VEHICLE", "Vehicle " + reg + " registered", user);
        return v;
    }

    @Transactional
    public Vehicle update(Long id, VehicleRequest r, String user) {
        Vehicle v = get(id);
        String reg = normalize(r.registrationNumber());
        if (repo.existsByRegistrationNumberIgnoreCaseAndIdNot(reg, id)) throw ApiException.conflict("Vehicle " + reg + " is already registered");
        v.setRegistrationNumber(reg);
        apply(v, r);
        activity.log("VEHICLE", "Vehicle " + reg + " updated", user);
        return repo.save(v);
    }

    @Transactional
    public void delete(Long id, String user) {
        Vehicle v = get(id);
        if (sessions.existsByVehicle(v)) throw ApiException.conflict("Vehicle has charging history and cannot be deleted");
        repo.delete(v);
        activity.log("VEHICLE", "Vehicle " + v.getRegistrationNumber() + " removed", user);
    }

    private static String normalize(String reg) { return reg.trim().toUpperCase().replaceAll("\\s+", ""); }
    private void apply(Vehicle v, VehicleRequest r) {
        v.setModel(r.model().trim());
        v.setBatteryCapacityKwh(r.batteryCapacityKwh());
        v.setOwnerName(r.ownerName().trim());
        v.setConnectorType(r.connectorType());
    }
}
