package com.volttrack.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity @Table(name = "vehicles") @Getter @Setter @NoArgsConstructor
public class Vehicle {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 20) private String registrationNumber;
    @Column(nullable = false, length = 100) private String model;
    @Column(nullable = false) private double batteryCapacityKwh;
    @Column(nullable = false, length = 100) private String ownerName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Station.Connector connectorType;
}
