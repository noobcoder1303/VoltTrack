package com.volttrack.service;

import com.volttrack.dto.Requests.StationRequest;
import com.volttrack.entity.Station;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.StationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service @RequiredArgsConstructor
public class StationService {
    private final StationRepository repo;
    private final ActivityService activity;

    public List<Station> search(String q, Station.Status status, String location) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        return repo.findByActiveTrueOrderByStationCodeAsc().stream()
                .filter(s -> needle.isEmpty() || (s.getName() + " " + s.getStationCode() + " " + s.getLocation()).toLowerCase().contains(needle))
                .filter(s -> status == null || s.getStatus() == status)
                .filter(s -> location == null || location.isBlank() || s.getLocation().toLowerCase().contains(location.toLowerCase()))
                .toList();
    }

    public Station get(Long id) {
        return repo.findById(id).filter(Station::isActive).orElseThrow(() -> ApiException.notFound("Station " + id));
    }

    @Transactional
    public Station create(StationRequest r, String user) {
        String code = r.stationCode().trim().toUpperCase();
        if (repo.existsByStationCodeIgnoreCase(code)) throw ApiException.conflict("Station ID " + code + " already exists");
        if (r.status() == Station.Status.OCCUPIED) throw ApiException.bad("A new station cannot be created as OCCUPIED");
        Station s = new Station();
        s.setStationCode(code);
        apply(s, r);
        s.setStatus(r.status() == null ? Station.Status.AVAILABLE : r.status());
        s = repo.save(s);
        ChargingNetworkManager.release(code); // register in the shared occupancy map
        activity.log("STATION", "Station " + code + " registered", user);
        return s;
    }

    @Transactional
    public Station update(Long id, StationRequest r, String user) {
        Station s = get(id);
        if (r.status() == Station.Status.OCCUPIED && s.getStatus() != Station.Status.OCCUPIED)
            throw ApiException.bad("Status OCCUPIED is set automatically when a session starts");
        boolean busy = s.getStatus() == Station.Status.OCCUPIED;
        if (busy && r.status() != null && r.status() != Station.Status.OCCUPIED)
            throw ApiException.conflict("Stop the active session before changing the status of an occupied station");
        apply(s, r);
        if (!busy && r.status() != null) s.setStatus(r.status());
        activity.log("STATION", "Station " + s.getStationCode() + " updated (" + s.getStatus() + ")", user);
        return repo.save(s);
    }

    @Transactional
    public void delete(Long id, String user) {
        Station s = get(id);
        if (s.getStatus() == Station.Status.OCCUPIED) throw ApiException.conflict("Cannot delete a station with an active session");
        s.setActive(false);            // soft delete keeps session/transaction history intact
        s.setStatus(Station.Status.OFFLINE);
        repo.save(s);
        activity.log("STATION", "Station " + s.getStationCode() + " deactivated", user);
    }

    private void apply(Station s, StationRequest r) {
        s.setName(r.name().trim());
        s.setLocation(r.location().trim());
        s.setConnectorType(r.connectorType());
        s.setMaxCapacityKw(r.maxCapacityKw());
    }
}
