package com.volttrack.entity;

import com.volttrack.service.ChargingNetworkManager;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity @Table(name = "stations") @Getter @Setter @NoArgsConstructor
public class Station {
    public enum Status { AVAILABLE, OCCUPIED, OFFLINE, MAINTENANCE }
    public enum Connector { CCS2, CHADEMO, TYPE2 }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 20) private String stationCode;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false, length = 150) private String location;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Connector connectorType;
    @Column(nullable = false) private double maxCapacityKw;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status = Status.AVAILABLE;
    @Column(nullable = false) private boolean active = true; // false = soft-deleted
    @Column(nullable = false) private LocalDateTime registeredAt = LocalDateTime.now();

    // Derived from the shared static maps in ChargingNetworkManager (not persisted).
    public int getOccupancy() { return ChargingNetworkManager.getOccupancy(stationCode); }
    public int getTotalSessions() { return ChargingNetworkManager.getStationSessionCount(stationCode); }
}
