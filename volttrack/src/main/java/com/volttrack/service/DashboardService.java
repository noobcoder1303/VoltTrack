package com.volttrack.service;

import com.volttrack.entity.*;
import com.volttrack.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service @RequiredArgsConstructor
public class DashboardService {
    private final StationRepository stations;
    private final VehicleRepository vehicles;
    private final SessionRepository sessions;
    private final TransactionRepository txs;
    private final ReportService reports;
    private final TariffService tariffService;
    private final ActivityService activity;

    public Map<String, Object> build() {
        LocalDate today = LocalDate.now();
        List<ChargingSession> allSessions = sessions.findAll();
        List<Transaction> allTx = txs.findAll();

        Map<String, Object> cards = new LinkedHashMap<>();
        cards.put("totalStations", stations.countByActiveTrue());
        cards.put("availableStations", stations.countByActiveTrueAndStatus(Station.Status.AVAILABLE));
        cards.put("occupiedStations", stations.countByActiveTrueAndStatus(Station.Status.OCCUPIED));
        cards.put("offlineStations", stations.countByActiveTrueAndStatus(Station.Status.OFFLINE));
        cards.put("maintenanceStations", stations.countByActiveTrueAndStatus(Station.Status.MAINTENANCE));
        cards.put("activeSessions", ChargingNetworkManager.getTotalActiveSessions());               // STATIC
        cards.put("totalVehicles", vehicles.count());
        cards.put("totalEnergyKwh", ChargingNetworkManager.round2(ChargingNetworkManager.getTotalEnergyConsumed())); // STATIC
        cards.put("totalSessionsGenerated", ChargingNetworkManager.getTotalSessionsGenerated());    // STATIC
        cards.put("totalRevenue", ChargingNetworkManager.round2(allTx.stream()
                .filter(t -> t.getPaymentStatus() == Transaction.PaymentStatus.PAID).mapToDouble(Transaction::getTotalAmount).sum()));
        cards.put("pendingRevenue", ChargingNetworkManager.round2(allTx.stream()
                .filter(t -> t.getPaymentStatus() == Transaction.PaymentStatus.PENDING).mapToDouble(Transaction::getTotalAmount).sum()));

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM");
        List<Map<String, Object>> energy = new ArrayList<>(), revenue = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            double e = allSessions.stream().filter(s -> s.getStatus() != ChargingSession.Status.CANCELLED && s.getStartTime().toLocalDate().equals(d))
                    .mapToDouble(ChargingSession::getEnergyKwh).sum();
            double r = allTx.stream().filter(t -> t.getPaymentStatus() == Transaction.PaymentStatus.PAID && t.getCreatedAt().toLocalDate().equals(d))
                    .mapToDouble(Transaction::getTotalAmount).sum();
            energy.add(Map.of("label", d.format(fmt), "value", ChargingNetworkManager.round2(e)));
            revenue.add(Map.of("label", d.format(fmt), "value", ChargingNetworkManager.round2(r)));
        }
        Map<String, Long> stats = new LinkedHashMap<>();
        for (ChargingSession.Status st : ChargingSession.Status.values())
            stats.put(st.name(), allSessions.stream().filter(s -> s.getStatus() == st).count());

        Map<String, Object> charts = new LinkedHashMap<>();
        charts.put("energy", energy);
        charts.put("revenue", revenue);
        charts.put("utilization", reports.utilization(today.minusDays(6), today, null));
        charts.put("sessionStats", stats);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cards", cards);
        m.put("tariff", tariffService.current());
        m.put("charts", charts);
        m.put("recentSessions", sessions.findTop5ByOrderByStartTimeDesc());
        m.put("recentTransactions", txs.findTop5ByOrderByCreatedAtDesc());
        m.put("stations", stations.findByActiveTrueOrderByStationCodeAsc());
        m.put("activity", activity.latest());
        return m;
    }
}
