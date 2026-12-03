package com.volttrack.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity @Table(name = "charging_sessions") @Getter @Setter @NoArgsConstructor
public class ChargingSession {
    public enum Status { ACTIVE, COMPLETED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 30) private String sessionRef;
    @ManyToOne(optional = false) @JoinColumn(name = "vehicle_id") private Vehicle vehicle;
    @ManyToOne(optional = false) @JoinColumn(name = "station_id") private Station station;
    @Column(nullable = false) private LocalDateTime startTime;
    private LocalDateTime endTime;
    @Column(nullable = false) private double energyKwh = 0;
    /** Tariff revision in force when the session started (pricing is frozen at start). */
    @ManyToOne @JoinColumn(name = "tariff_id") private Tariff tariff;
    @Column(nullable = false) private double appliedRate;          // INR/kWh frozen at start (peak/off-peak resolved)
    @Column(nullable = false) private double serviceFeePercent;    // frozen at start
    @Column(nullable = false) private double totalCost = 0;        // running estimate while ACTIVE, final when COMPLETED
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status = Status.ACTIVE;
}
