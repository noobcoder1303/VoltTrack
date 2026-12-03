package com.volttrack.entity;

import com.volttrack.service.ChargingNetworkManager.TariffSnapshot;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/** One row per tariff revision. Exactly one row has active=true (the current tariff). */
@Entity @Table(name = "tariffs") @Getter @Setter @NoArgsConstructor
public class Tariff {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private double ratePerKwh;
    private Double peakRate;
    private Double offPeakRate;
    @Column(nullable = false) private int peakStartHour = 18;
    @Column(nullable = false) private int peakEndHour = 22;
    @Column(nullable = false) private int offPeakStartHour = 23;
    @Column(nullable = false) private int offPeakEndHour = 6;
    @Column(nullable = false) private double serviceFeePercent = 0;
    @Column(nullable = false) private boolean active = true;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    @Column(length = 50) private String createdBy;

    public TariffSnapshot toSnapshot() {
        return new TariffSnapshot(id, ratePerKwh, peakRate, offPeakRate, peakStartHour, peakEndHour,
                offPeakStartHour, offPeakEndHour, serviceFeePercent);
    }
}
