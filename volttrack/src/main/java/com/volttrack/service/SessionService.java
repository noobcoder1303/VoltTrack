package com.volttrack.service;

import com.volttrack.entity.*;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service @RequiredArgsConstructor
public class SessionService {
    private final SessionRepository sessions;
    private final VehicleRepository vehicles;
    private final StationRepository stations;
    private final TariffRepository tariffs;
    private final TransactionRepository transactions;
    private final ActivityService activity;

    public List<ChargingSession> list(ChargingSession.Status status) {
        return status == null ? sessions.findAllByOrderByStartTimeDesc() : sessions.findByStatusOrderByStartTimeDesc(status);
    }
    public ChargingSession get(Long id) { return sessions.findById(id).orElseThrow(() -> ApiException.notFound("Session " + id)); }
    public List<ChargingSession> forVehicle(Long vehicleId) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle " + vehicleId));
        return sessions.findByVehicleOrderByStartTimeDesc(v);
    }

    @Transactional
    public ChargingSession start(Long vehicleId, Long stationId, String user) {
        Vehicle v = vehicles.findById(vehicleId).orElseThrow(() -> ApiException.notFound("Vehicle " + vehicleId));
        Station s = stations.findById(stationId).orElseThrow(() -> ApiException.notFound("Station " + stationId));

        ChargingNetworkManager.validateChargingEligibility(s, v);                       // STATIC business rule
        if (sessions.existsByVehicleAndStatus(v, ChargingSession.Status.ACTIVE))
            throw ApiException.conflict("Vehicle " + v.getRegistrationNumber() + " already has an active session");
        if (sessions.existsByStationAndStatus(s, ChargingSession.Status.ACTIVE))
            throw ApiException.conflict("Station " + s.getStationCode() + " already has an active session");
        if (!ChargingNetworkManager.tryOccupy(s.getStationCode()))                      // STATIC atomic guard (race-safe)
            throw ApiException.conflict("Station " + s.getStationCode() + " was just taken by another session");

        try {
            var tariff = ChargingNetworkManager.getCurrentTariff();                     // STATIC shared tariff
            LocalDateTime now = LocalDateTime.now();
            ChargingSession cs = new ChargingSession();
            cs.setSessionRef(ChargingNetworkManager.generateSessionReference(now));     // STATIC
            cs.setVehicle(v); cs.setStation(s); cs.setStartTime(now);
            cs.setTariff(tariff.tariffId() == null ? null : tariffs.findById(tariff.tariffId()).orElse(null));
            cs.setAppliedRate(ChargingNetworkManager.resolveRate(tariff, now));         // frozen for this session
            cs.setServiceFeePercent(tariff.serviceFeePercent());
            s.setStatus(Station.Status.OCCUPIED);
            stations.save(s);
            cs = sessions.save(cs);
            ChargingNetworkManager.sessionStarted(s.getStationCode());                  // STATIC counters
            activity.log("SESSION", cs.getSessionRef() + " started: " + v.getRegistrationNumber() + " at " + s.getStationCode(), user);
            return cs;
        } catch (RuntimeException e) {
            ChargingNetworkManager.release(s.getStationCode());
            throw e;
        }
    }

    /** Simulation only: the operator adds kWh by hand; no real hardware telemetry exists. */
    @Transactional
    public ChargingSession simulateEnergy(Long id, double kwh, String user) {
        ChargingSession cs = get(id);
        if (cs.getStatus() != ChargingSession.Status.ACTIVE) throw ApiException.conflict("Session is " + cs.getStatus() + ", not ACTIVE");
        if (kwh <= 0) throw ApiException.bad("Energy must be positive");
        double newTotal = ChargingNetworkManager.round2(cs.getEnergyKwh() + kwh);
        if (newTotal > cs.getVehicle().getBatteryCapacityKwh())
            throw ApiException.bad("Exceeds vehicle battery capacity (" + cs.getVehicle().getBatteryCapacityKwh() + " kWh)");
        cs.setEnergyKwh(newTotal);
        cs.setTotalCost(ChargingNetworkManager.calculateTotalCost(newTotal, cs.getAppliedRate(), cs.getServiceFeePercent()));
        ChargingNetworkManager.addEnergy(kwh);                                          // STATIC running total
        return sessions.save(cs);
    }

    @Transactional
    public ChargingSession stop(Long id, String user) {
        ChargingSession cs = get(id);
        if (cs.getStatus() != ChargingSession.Status.ACTIVE) throw ApiException.conflict("Session is already " + cs.getStatus());
        cs.setEndTime(LocalDateTime.now());
        Station st = cs.getStation();

        if (cs.getEnergyKwh() <= 0) {                                                   // nothing delivered -> no bill
            cs.setStatus(ChargingSession.Status.CANCELLED);
            cs.setTotalCost(0);
        } else {
            cs.setStatus(ChargingSession.Status.COMPLETED);
            double energyCost = ChargingNetworkManager.calculateChargingCost(cs.getEnergyKwh(), cs.getAppliedRate());
            double fee = ChargingNetworkManager.calculateServiceFee(energyCost, cs.getServiceFeePercent());
            cs.setTotalCost(ChargingNetworkManager.round2(energyCost + fee));
            Transaction t = new Transaction();
            t.setTxnRef(cs.getSessionRef().replace("VT-S-", "VT-T-"));
            t.setSession(cs);
            t.setEnergyKwh(cs.getEnergyKwh());
            t.setAppliedRate(cs.getAppliedRate());
            t.setServiceFeePercent(cs.getServiceFeePercent());
            t.setEnergyCost(energyCost); t.setServiceFee(fee); t.setTotalAmount(cs.getTotalCost());
            transactions.save(t);
        }
        if (st.getStatus() == Station.Status.OCCUPIED) { st.setStatus(Station.Status.AVAILABLE); stations.save(st); }
        sessions.save(cs);
        ChargingNetworkManager.sessionEnded(st.getStationCode());                       // STATIC counters + occupancy
        activity.log("SESSION", cs.getSessionRef() + " " + cs.getStatus().name().toLowerCase() + " - " + cs.getEnergyKwh() + " kWh", user);
        return cs;
    }
}
