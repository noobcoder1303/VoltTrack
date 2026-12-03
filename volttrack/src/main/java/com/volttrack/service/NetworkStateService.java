package com.volttrack.service;

import com.volttrack.entity.*;
import com.volttrack.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** Bridges MySQL (source of truth) and the static state in ChargingNetworkManager. */
@Service @RequiredArgsConstructor
public class NetworkStateService {
    private final SessionRepository sessions;
    private final StationRepository stations;
    private final TariffRepository tariffs;

    @Transactional(readOnly = true)
    public void reconcile() {
        Map<String, Integer> occupancy = new HashMap<>(), counters = new HashMap<>();
        for (Station s : stations.findByActiveTrueOrderByStationCodeAsc()) occupancy.put(s.getStationCode(), 0);
        int active = 0; double energy = 0;
        List<ChargingSession> all = sessions.findAll();
        for (ChargingSession s : all) {
            String code = s.getStation().getStationCode();
            counters.merge(code, 1, Integer::sum);
            energy += s.getEnergyKwh();
            if (s.getStatus() == ChargingSession.Status.ACTIVE) { active++; occupancy.put(code, 1); }
        }
        Tariff t = tariffs.findFirstByActiveTrueOrderByCreatedAtDesc().orElse(null);
        ChargingNetworkManager.reconcile(active, all.size(), energy, occupancy, counters, t == null ? null : t.toSnapshot());
    }

    public Map<String, Object> state() { return ChargingNetworkManager.snapshotState(); }
}
