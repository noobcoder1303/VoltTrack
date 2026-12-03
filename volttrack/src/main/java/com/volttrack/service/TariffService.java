package com.volttrack.service;

import com.volttrack.dto.Requests.TariffRequest;
import com.volttrack.entity.Tariff;
import com.volttrack.exception.ApiException;
import com.volttrack.repository.TariffRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service @RequiredArgsConstructor
public class TariffService {
    private final TariffRepository repo;
    private final ActivityService activity;

    /** Current tariff row plus what the STATIC pricing helpers say applies right now. */
    public Map<String, Object> current() {
        Tariff t = repo.findFirstByActiveTrueOrderByCreatedAtDesc().orElseThrow(() -> ApiException.notFound("Tariff"));
        var snap = ChargingNetworkManager.getCurrentTariff();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tariff", t);
        m.put("effectiveRateNow", ChargingNetworkManager.resolveRate(snap, LocalDateTime.now()));
        m.put("period", ChargingNetworkManager.periodAt(snap, LocalDateTime.now()));
        return m;
    }

    public List<Tariff> history() { return repo.findAllByOrderByCreatedAtDesc(); }

    @Transactional
    public Tariff update(TariffRequest r, String user) {
        Integer ps = r.peakStartHour(), pe = r.peakEndHour(), os = r.offPeakStartHour(), oe = r.offPeakEndHour();
        if (r.peakRate() != null && (ps == null || pe == null || ps.equals(pe)))
            throw ApiException.bad("Peak rate needs different peak start and end hours");
        if (r.offPeakRate() != null && (os == null || oe == null || os.equals(oe)))
            throw ApiException.bad("Off-peak rate needs different off-peak start and end hours");

        repo.findFirstByActiveTrueOrderByCreatedAtDesc().ifPresent(old -> { old.setActive(false); repo.save(old); });
        Tariff t = new Tariff();
        t.setRatePerKwh(r.ratePerKwh());
        t.setPeakRate(r.peakRate());
        t.setOffPeakRate(r.offPeakRate());
        if (ps != null) t.setPeakStartHour(ps);
        if (pe != null) t.setPeakEndHour(pe);
        if (os != null) t.setOffPeakStartHour(os);
        if (oe != null) t.setOffPeakEndHour(oe);
        t.setServiceFeePercent(r.serviceFeePercent());
        t.setCreatedBy(user);
        t = repo.save(t);

        ChargingNetworkManager.updateTariff(t.toSnapshot()); // STATIC shared tariff -> affects all later sessions
        activity.log("TARIFF", String.format("Tariff updated: base INR %.2f/kWh, service fee %.1f%%", t.getRatePerKwh(), t.getServiceFeePercent()), user);
        return t;
    }
}
