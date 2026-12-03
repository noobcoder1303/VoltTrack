package com.volttrack.service;

import com.volttrack.entity.Station;
import com.volttrack.entity.Vehicle;
import com.volttrack.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ============================================================================
 *  STATIC MEMBERS HUB - centralised, JVM-wide shared state and shared operations
 * ============================================================================
 * MySQL is the source of truth. The static fields below are a fast, thread-safe
 * in-memory view that is (re)built from the database at startup and on demand
 * via {@link #reconcile}. They are NOT per-station/vehicle/session data.
 *
 * Why static? Every controller/service request in this JVM must see the SAME
 * tariff, counters and occupancy flags, and the pricing maths must be identical
 * everywhere (sessions, billing, seeding, reports) - so they live in one place.
 * Limitation: static state is per-JVM; running several server instances would
 * need a shared cache or DB-only reads (documented in the README).
 */
public final class ChargingNetworkManager {
    private ChargingNetworkManager() {}

    /** Immutable tariff view held in a static volatile field (swapped atomically on update). */
    public record TariffSnapshot(Long tariffId, double baseRate, Double peakRate, Double offPeakRate,
                                 int peakStartHour, int peakEndHour, int offPeakStartHour, int offPeakEndHour,
                                 double serviceFeePercent) {}

    // ---------------------------- STATIC VARIABLES ----------------------------
    /** [STATIC] live count of ACTIVE sessions - shown on the dashboard. */
    private static final AtomicInteger totalActiveSessions = new AtomicInteger();
    /** [STATIC] lifetime session counter - drives unique session references. */
    private static final AtomicInteger totalSessionsGenerated = new AtomicInteger();
    /** [STATIC] total energy delivered, stored in Wh to keep the atomic arithmetic exact. */
    private static final AtomicLong totalEnergyWh = new AtomicLong();
    /** [STATIC] stationCode -> 0/1 occupancy; used as an atomic "reservation" guard on session start. */
    private static final Map<String, Integer> stationOccupancy = new ConcurrentHashMap<>();
    /** [STATIC] stationCode -> number of sessions ever started at that station. */
    private static final Map<String, Integer> stationSessionCounters = new ConcurrentHashMap<>();
    /** [STATIC] the centrally managed tariff (base rate, peak/off-peak, service fee). */
    private static volatile TariffSnapshot currentTariff =
            new TariffSnapshot(null, 15.0, null, null, 18, 22, 23, 6, 0.0);

    // ------------------------- STATIC STATE MANAGEMENT -------------------------
    /** [STATIC METHOD] Rebuild all shared state from database values (startup / manual reconcile). */
    public static synchronized void reconcile(int active, int generated, double energyKwh,
                                              Map<String, Integer> occupancy, Map<String, Integer> counters,
                                              TariffSnapshot tariff) {
        totalActiveSessions.set(active);
        totalSessionsGenerated.set(generated);
        totalEnergyWh.set(Math.round(energyKwh * 1000));
        stationOccupancy.clear(); stationOccupancy.putAll(occupancy);
        stationSessionCounters.clear(); stationSessionCounters.putAll(counters);
        if (tariff != null) currentTariff = tariff;
    }

    /** [STATIC METHOD] Atomically claim a station (0 -> 1). Returns false if somebody else holds it. */
    public static boolean tryOccupy(String stationCode) {
        boolean[] claimed = {false};
        stationOccupancy.compute(stationCode, (k, v) -> {
            if (v == null || v == 0) { claimed[0] = true; return 1; }
            return v;
        });
        return claimed[0];
    }
    public static void release(String stationCode) { stationOccupancy.put(stationCode, 0); }
    public static void sessionStarted(String stationCode) {
        totalActiveSessions.incrementAndGet();
        stationSessionCounters.merge(stationCode, 1, Integer::sum);
    }
    public static void sessionEnded(String stationCode) {
        totalActiveSessions.updateAndGet(v -> Math.max(0, v - 1));
        release(stationCode);
    }
    public static void addEnergy(double kwh) { totalEnergyWh.addAndGet(Math.round(kwh * 1000)); }

    public static int getOccupancy(String stationCode) { return stationOccupancy.getOrDefault(stationCode, 0); }
    public static int getStationSessionCount(String stationCode) { return stationSessionCounters.getOrDefault(stationCode, 0); }
    public static int getTotalActiveSessions() { return totalActiveSessions.get(); }
    public static int getTotalSessionsGenerated() { return totalSessionsGenerated.get(); }
    public static double getTotalEnergyConsumed() { return totalEnergyWh.get() / 1000.0; }

    // ------------------------------ TARIFF (static) ------------------------------
    public static TariffSnapshot getCurrentTariff() { return currentTariff; }
    public static double getCurrentElectricityRate() { return currentTariff.baseRate(); }
    /** Called by TariffService after an admin saves a new tariff -> every later session picks it up. */
    public static void updateTariff(TariffSnapshot t) { currentTariff = t; }

    private static boolean inWindow(int hour, int start, int end) {
        return start == end ? false : (start < end ? hour >= start && hour < end : hour >= start || hour < end);
    }
    /** [STATIC METHOD] PEAK / OFF_PEAK / STANDARD for a given moment. */
    public static String periodAt(TariffSnapshot t, LocalDateTime at) {
        int h = at.getHour();
        if (t.peakRate() != null && inWindow(h, t.peakStartHour(), t.peakEndHour())) return "PEAK";
        if (t.offPeakRate() != null && inWindow(h, t.offPeakStartHour(), t.offPeakEndHour())) return "OFF_PEAK";
        return "STANDARD";
    }
    /** [STATIC METHOD] INR/kWh applicable at a given moment. */
    public static double resolveRate(TariffSnapshot t, LocalDateTime at) {
        return switch (periodAt(t, at)) {
            case "PEAK" -> t.peakRate();
            case "OFF_PEAK" -> t.offPeakRate();
            default -> t.baseRate();
        };
    }

    // --------------------------- SHARED BILLING MATHS ---------------------------
    public static double round2(double v) { return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue(); }
    /** [STATIC METHOD] energy cost = kWh x rate */
    public static double calculateChargingCost(double kwh, double rate) {
        if (kwh < 0 || rate < 0) throw ApiException.bad("Energy and rate must not be negative");
        return round2(kwh * rate);
    }
    /** [STATIC METHOD] service fee = percentage of energy cost */
    public static double calculateServiceFee(double energyCost, double feePercent) { return round2(energyCost * feePercent / 100.0); }
    /** [STATIC METHOD] energy cost + service fee */
    public static double calculateTotalCost(double kwh, double rate, double feePercent) {
        double cost = calculateChargingCost(kwh, rate);
        return round2(cost + calculateServiceFee(cost, feePercent));
    }
    /** [STATIC METHOD] busy minutes / period minutes, capped at 100. */
    public static double calculateUtilizationPercentage(double busyMinutes, double periodMinutes) {
        if (periodMinutes <= 0) return 0;
        return round2(Math.min(100.0, busyMinutes * 100.0 / periodMinutes));
    }
    /** [STATIC METHOD] unique, human-readable reference, e.g. VT-S-20261203-00031 */
    public static String generateSessionReference(LocalDateTime when) {
        return String.format("VT-S-%tY%<tm%<td-%05d", when, totalSessionsGenerated.incrementAndGet());
    }

    /** [STATIC METHOD] Business rules checked before any session may start. */
    public static void validateChargingEligibility(Station s, Vehicle v) {
        if (!s.isActive()) throw ApiException.notFound("Station");
        if (s.getStatus() == Station.Status.OFFLINE) throw new ApiException(HttpStatus.CONFLICT, "Station " + s.getStationCode() + " is offline");
        if (s.getStatus() == Station.Status.MAINTENANCE) throw new ApiException(HttpStatus.CONFLICT, "Station " + s.getStationCode() + " is under maintenance");
        if (s.getStatus() == Station.Status.OCCUPIED || getOccupancy(s.getStationCode()) > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Station " + s.getStationCode() + " is already occupied");
        if (s.getConnectorType() != v.getConnectorType())
            throw ApiException.bad("Connector mismatch: vehicle needs " + v.getConnectorType() + " but station has " + s.getConnectorType());
    }

    /** Snapshot for the Settings page - shows the static members live. */
    public static Map<String, Object> snapshotState() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalActiveSessions", getTotalActiveSessions());
        m.put("totalSessionsGenerated", getTotalSessionsGenerated());
        m.put("totalEnergyConsumedKwh", round2(getTotalEnergyConsumed()));
        m.put("currentElectricityRate", getCurrentElectricityRate());
        m.put("currentTariff", currentTariff);
        m.put("stationOccupancy", new TreeMap<>(stationOccupancy));
        m.put("stationSessionCounters", new TreeMap<>(stationSessionCounters));
        return m;
    }
}
