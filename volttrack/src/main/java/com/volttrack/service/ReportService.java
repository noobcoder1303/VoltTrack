package com.volttrack.service;

import com.volttrack.entity.*;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.temporal.IsoFields;
import java.util.*;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor
public class ReportService {
    private final SessionRepository sessions;
    private final TransactionRepository txs;
    private final StationRepository stations;

    private static LocalDate[] range(LocalDate from, LocalDate to) {
        LocalDate t = to == null ? LocalDate.now() : to;
        LocalDate f = from == null ? t.minusDays(29) : from;
        if (f.isAfter(t)) throw ApiException.bad("'from' must not be after 'to'");
        return new LocalDate[]{f, t};
    }
    private static boolean in(LocalDateTime x, LocalDate f, LocalDate t) {
        return x != null && !x.toLocalDate().isBefore(f) && !x.toLocalDate().isAfter(t);
    }
    private static Map<String, Object> pt(String label, double v) { return Map.of("label", label, "value", ChargingNetworkManager.round2(v)); }

    private List<ChargingSession> completed(LocalDate f, LocalDate t, Long stationId) {
        return sessions.findAllByOrderByStartTimeDesc().stream()
                .filter(s -> s.getStatus() == ChargingSession.Status.COMPLETED && in(s.getEndTime(), f, t))
                .filter(s -> stationId == null || s.getStation().getId().equals(stationId)).toList();
    }

    public Map<String, Object> revenue(LocalDate from, LocalDate to, Long stationId) {
        LocalDate[] r = range(from, to);
        List<Transaction> paid = txs.findAllByOrderByCreatedAtDesc().stream()
                .filter(x -> x.getPaymentStatus() == Transaction.PaymentStatus.PAID)
                .filter(x -> in(x.getSession().getEndTime(), r[0], r[1]))
                .filter(x -> stationId == null || x.getSession().getStation().getId().equals(stationId)).toList();
        List<ChargingSession> done = completed(r[0], r[1], stationId);

        Map<LocalDate, Double> byDay = new TreeMap<>();
        for (LocalDate d = r[0]; !d.isAfter(r[1]); d = d.plusDays(1)) byDay.put(d, 0.0);
        paid.forEach(x -> byDay.merge(x.getSession().getEndTime().toLocalDate(), x.getTotalAmount(), Double::sum));

        Map<String, Double> byStation = paid.stream().collect(Collectors.groupingBy(
                x -> x.getSession().getStation().getStationCode(), Collectors.summingDouble(Transaction::getTotalAmount)));

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalRevenue", ChargingNetworkManager.round2(paid.stream().mapToDouble(Transaction::getTotalAmount).sum()));
        m.put("completedSessions", done.size());
        m.put("averageCost", ChargingNetworkManager.round2(done.stream().mapToDouble(ChargingSession::getTotalCost).average().orElse(0)));
        m.put("daily", byDay.entrySet().stream().map(e -> pt(e.getKey().toString(), e.getValue())).toList());
        m.put("byStation", byStation.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> pt(e.getKey(), e.getValue())).toList());
        return m;
    }

    public Map<String, Object> energy(LocalDate from, LocalDate to, Long stationId) {
        LocalDate[] r = range(from, to);
        List<ChargingSession> done = completed(r[0], r[1], stationId);
        Map<String, Double> daily = new TreeMap<>(), weekly = new TreeMap<>(), monthly = new TreeMap<>();
        for (LocalDate d = r[0]; !d.isAfter(r[1]); d = d.plusDays(1)) daily.put(d.toString(), 0.0);
        for (ChargingSession s : done) {
            LocalDate d = s.getEndTime().toLocalDate();
            daily.merge(d.toString(), s.getEnergyKwh(), Double::sum);
            weekly.merge(d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + String.format("%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)), s.getEnergyKwh(), Double::sum);
            monthly.merge(YearMonth.from(d).toString(), s.getEnergyKwh(), Double::sum);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalEnergyKwh", ChargingNetworkManager.round2(done.stream().mapToDouble(ChargingSession::getEnergyKwh).sum()));
        m.put("daily", daily.entrySet().stream().map(e -> pt(e.getKey(), e.getValue())).toList());
        m.put("weekly", weekly.entrySet().stream().map(e -> pt(e.getKey(), e.getValue())).toList());
        m.put("monthly", monthly.entrySet().stream().map(e -> pt(e.getKey(), e.getValue())).toList());
        return m;
    }

    /** Utilisation = minutes a station spent charging / minutes in the period (uses the static helper). */
    public List<Map<String, Object>> utilization(LocalDate from, LocalDate to, Long stationId) {
        LocalDate[] r = range(from, to);
        LocalDateTime rs = r[0].atStartOfDay(), re = r[1].plusDays(1).atStartOfDay(), now = LocalDateTime.now();
        double period = Duration.between(rs, re).toMinutes();
        List<ChargingSession> all = sessions.findAll().stream().filter(s -> s.getStatus() != ChargingSession.Status.CANCELLED).toList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Station st : stations.findByActiveTrueOrderByStationCodeAsc()) {
            if (stationId != null && !st.getId().equals(stationId)) continue;
            double busy = 0, kwh = 0; int count = 0;
            for (ChargingSession s : all) {
                if (!s.getStation().getId().equals(st.getId())) continue;
                LocalDateTime a = s.getStartTime().isAfter(rs) ? s.getStartTime() : rs;
                LocalDateTime endAt = s.getEndTime() == null ? now : s.getEndTime();
                LocalDateTime b = endAt.isBefore(re) ? endAt : re;
                if (b.isAfter(a)) { busy += Duration.between(a, b).toMinutes(); kwh += s.getEnergyKwh(); count++; }
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("stationId", st.getId()); m.put("code", st.getStationCode()); m.put("station", st.getName());
            m.put("sessions", count);
            m.put("lifetimeSessions", ChargingNetworkManager.getStationSessionCount(st.getStationCode())); // static counter
            m.put("energyKwh", ChargingNetworkManager.round2(kwh));
            m.put("busyMinutes", Math.round(busy));
            m.put("utilizationPercent", ChargingNetworkManager.calculateUtilizationPercentage(busy, period));
            out.add(m);
        }
        out.sort((x, y) -> Integer.compare((int) y.get("sessions"), (int) x.get("sessions")));
        return out;
    }

    public String exportCsv(LocalDate from, LocalDate to, Long stationId) {
        LocalDate[] r = range(from, to);
        StringBuilder sb = new StringBuilder("Session,Station,Vehicle,Start,End,Energy kWh,Rate INR/kWh,Service fee %,Total INR\n");
        for (ChargingSession s : completed(r[0], r[1], stationId)) {
            sb.append(String.join(",", s.getSessionRef(), q(s.getStation().getStationCode()), q(s.getVehicle().getRegistrationNumber()),
                    s.getStartTime().toString(), s.getEndTime().toString(), String.valueOf(s.getEnergyKwh()),
                    String.valueOf(s.getAppliedRate()), String.valueOf(s.getServiceFeePercent()), String.valueOf(s.getTotalCost()))).append('\n');
        }
        return sb.toString();
    }
    private static String q(String v) { return "\"" + v.replace("\"", "\"\"") + "\""; }
}
