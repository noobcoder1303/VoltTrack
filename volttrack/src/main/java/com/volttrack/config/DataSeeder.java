package com.volttrack.config;

import com.volttrack.entity.*;
import com.volttrack.repository.*;
import com.volttrack.service.ChargingNetworkManager;
import com.volttrack.service.NetworkStateService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Seeds demo data on first start (empty DB), then always reconciles the static counters from the DB. */
@Component @RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {
    private final UserRepository users;
    private final StationRepository stationRepo;
    private final VehicleRepository vehicleRepo;
    private final TariffRepository tariffRepo;
    private final SessionRepository sessionRepo;
    private final TransactionRepository txRepo;
    private final ActivityLogRepository logRepo;
    private final PasswordEncoder encoder;
    private final NetworkStateService network;

    @Override @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() == 0) seed();
        network.reconcile();
    }

    private void seed() {
        users.save(user("admin", "Admin@123", "Aarav Mehta", User.Role.ADMIN));
        users.save(user("operator", "Operator@123", "Divya Iyer", User.Role.OPERATOR));

        Station.Connector CCS = Station.Connector.CCS2, CHA = Station.Connector.CHADEMO, T2 = Station.Connector.TYPE2;
        List<Station> st = stationRepo.saveAll(List.of(
                station("VT-001", "Hitech City Hub", "Hitech City, Hyderabad", CCS, 60, Station.Status.AVAILABLE),
                station("VT-002", "Gachibowli Fast Plaza", "Gachibowli, Hyderabad", CCS, 120, Station.Status.AVAILABLE),
                station("VT-003", "Banjara Hills Point", "Banjara Hills, Hyderabad", T2, 22, Station.Status.AVAILABLE),
                station("VT-004", "Jubilee Hills Charge", "Jubilee Hills, Hyderabad", CHA, 50, Station.Status.AVAILABLE),
                station("VT-005", "Madhapur Tech Park", "Madhapur, Hyderabad", CCS, 50, Station.Status.AVAILABLE),
                station("VT-006", "Kondapur Junction", "Kondapur, Hyderabad", T2, 22, Station.Status.AVAILABLE),
                station("VT-007", "Secunderabad Central", "Secunderabad, Hyderabad", CCS, 60, Station.Status.AVAILABLE),
                station("VT-008", "Begumpet Bay", "Begumpet, Hyderabad", CHA, 50, Station.Status.MAINTENANCE),
                station("VT-009", "Kukatpally Express", "Kukatpally, Hyderabad", CCS, 120, Station.Status.OFFLINE),
                station("VT-010", "Airport Shamshabad", "Shamshabad, Hyderabad", T2, 22, Station.Status.AVAILABLE)));

        Object[][] vs = {
                {"TS09EV1001", "Tata Nexon EV", 40.5, "Arjun Reddy", CCS}, {"TS09EV1002", "MG ZS EV", 50.3, "Priya Sharma", CCS},
                {"TS10EV2003", "Hyundai Kona Electric", 39.2, "Rahul Verma", CCS}, {"TS08EV3004", "Nissan Leaf", 40.0, "Sneha Rao", CHA},
                {"TS07EV4005", "MG Comet EV", 17.3, "Kiran Kumar", T2}, {"TS09EV5006", "Mahindra XUV400", 39.4, "Anita Desai", CCS},
                {"TS11EV6007", "BYD Atto 3", 60.5, "Vikram Singh", CCS}, {"TS09EV7008", "Tata Tiago EV", 24.0, "Meera Nair", T2},
                {"TS12EV8009", "Kia EV6", 77.4, "Sandeep Goud", CCS}, {"TS09EV9010", "Citroen eC3", 29.2, "Lakshmi Devi", CCS},
                {"TS10EV1011", "Nissan Leaf Plus", 62.0, "Farhan Ali", CHA}, {"TS07EV1212", "Tata Tigor EV", 26.0, "Ravi Teja", T2}};
        List<Vehicle> veh = new ArrayList<>();
        for (Object[] o : vs) {
            Vehicle v = new Vehicle();
            v.setRegistrationNumber((String) o[0]); v.setModel((String) o[1]); v.setBatteryCapacityKwh((Double) o[2]);
            v.setOwnerName((String) o[3]); v.setConnectorType((Station.Connector) o[4]);
            veh.add(vehicleRepo.save(v));
        }

        Tariff t1 = tariff(14.0, null, null, 3, 60, false), t2 = tariff(15.5, null, null, 4, 35, false),
               t3 = tariff(17.0, 22.0, 13.0, 5, 14, false), t4 = tariff(18.0, 24.0, 14.0, 5, 7, true);

        Random rnd = new Random(42);
        for (int i = 0; i < 110; i++) {
            Vehicle v = veh.get(rnd.nextInt(veh.size()));
            List<Station> compat = st.stream().filter(s -> s.getConnectorType() == v.getConnectorType()).toList();
            Station s = compat.get(rnd.nextInt(compat.size()));
            int daysAgo = 1 + rnd.nextInt(20);
            LocalDateTime start = LocalDate.now().minusDays(daysAgo).atTime(6 + rnd.nextInt(16), rnd.nextInt(60));
            boolean cancelled = i % 37 == 0;
            double energy = cancelled ? 0 : ChargingNetworkManager.round2(4 + rnd.nextDouble() * (v.getBatteryCapacityKwh() * 0.75 - 4));
            double kw = Math.min(s.getMaxCapacityKw(), 45) * 0.85;
            LocalDateTime end = start.plusMinutes(Math.max(5, Math.round(energy / kw * 60)));
            Tariff t = daysAgo < 7 ? t4 : daysAgo < 14 ? t3 : daysAgo < 35 ? t2 : t1;
            double rate = ChargingNetworkManager.resolveRate(t.toSnapshot(), start);

            ChargingSession cs = baseSession(v, s, start, t, rate);
            cs.setEndTime(end); cs.setEnergyKwh(energy);
            cs.setStatus(cancelled ? ChargingSession.Status.CANCELLED : ChargingSession.Status.COMPLETED);
            cs.setTotalCost(ChargingNetworkManager.calculateTotalCost(energy, rate, t.getServiceFeePercent()));
            cs = sessionRepo.save(cs);
            if (cancelled) continue;

            double cost = ChargingNetworkManager.calculateChargingCost(energy, rate);
            double fee = ChargingNetworkManager.calculateServiceFee(cost, t.getServiceFeePercent());
            Transaction tx = new Transaction();
            tx.setTxnRef(cs.getSessionRef().replace("VT-S-", "VT-T-")); tx.setSession(cs);
            tx.setEnergyKwh(energy); tx.setAppliedRate(rate); tx.setServiceFeePercent(t.getServiceFeePercent());
            tx.setEnergyCost(cost); tx.setServiceFee(fee); tx.setTotalAmount(cs.getTotalCost()); tx.setCreatedAt(end);
            double p = rnd.nextDouble();
            tx.setPaymentStatus(p < 0.82 ? Transaction.PaymentStatus.PAID : p < 0.94 ? Transaction.PaymentStatus.PENDING : Transaction.PaymentStatus.FAILED);
            if (tx.getPaymentStatus() == Transaction.PaymentStatus.PAID) tx.setPaidAt(end.plusMinutes(3));
            txRepo.save(tx);
        }

        // two live sessions (VT-001 / VT-004)
        activeSession(veh.get(0), st.get(0), 25, 8.4, t4);
        activeSession(veh.get(3), st.get(3), 12, 3.6, t4);

        log("TARIFF", "Tariff updated: base INR 18.00/kWh, service fee 5.0%", "admin", 7 * 24 * 60);
        log("STATION", "Station VT-009 went offline", "admin", 3 * 24 * 60);
        log("STATION", "Station VT-008 moved to maintenance", "operator", 26 * 60);
        log("VEHICLE", "Vehicle TS07EV1212 registered", "operator", 5 * 60);
    }

    private ChargingSession baseSession(Vehicle v, Station s, LocalDateTime start, Tariff t, double rate) {
        ChargingSession cs = new ChargingSession();
        cs.setSessionRef(ChargingNetworkManager.generateSessionReference(start));
        cs.setVehicle(v); cs.setStation(s); cs.setStartTime(start); cs.setTariff(t);
        cs.setAppliedRate(rate); cs.setServiceFeePercent(t.getServiceFeePercent());
        return cs;
    }

    private void activeSession(Vehicle v, Station s, int minutesAgo, double kwh, Tariff t) {
        LocalDateTime start = LocalDateTime.now().minusMinutes(minutesAgo);
        double rate = ChargingNetworkManager.resolveRate(t.toSnapshot(), start);
        ChargingSession cs = baseSession(v, s, start, t, rate);
        cs.setEnergyKwh(kwh);
        cs.setTotalCost(ChargingNetworkManager.calculateTotalCost(kwh, rate, t.getServiceFeePercent()));
        sessionRepo.save(cs);
        s.setStatus(Station.Status.OCCUPIED);
        stationRepo.save(s);
    }

    private User user(String name, String pw, String full, User.Role role) {
        User u = new User();
        u.setUsername(name); u.setPasswordHash(encoder.encode(pw)); u.setFullName(full); u.setRole(role);
        return u;
    }
    private Station station(String code, String name, String loc, Station.Connector c, double kw, Station.Status status) {
        Station s = new Station();
        s.setStationCode(code); s.setName(name); s.setLocation(loc); s.setConnectorType(c);
        s.setMaxCapacityKw(kw); s.setStatus(status); s.setRegisteredAt(LocalDateTime.now().minusDays(90));
        return s;
    }
    private Tariff tariff(double base, Double peak, Double off, double fee, int daysAgo, boolean active) {
        Tariff t = new Tariff();
        t.setRatePerKwh(base); t.setPeakRate(peak); t.setOffPeakRate(off); t.setServiceFeePercent(fee);
        t.setActive(active); t.setCreatedBy("admin"); t.setCreatedAt(LocalDateTime.now().minusDays(daysAgo));
        return tariffRepo.save(t);
    }
    private void log(String type, String msg, String user, int minutesAgo) {
        ActivityLog a = new ActivityLog();
        a.setType(type); a.setMessage(msg); a.setPerformedBy(user); a.setCreatedAt(LocalDateTime.now().minusMinutes(minutesAgo));
        logRepo.save(a);
    }
}
