package com.volttrack.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

/** Billing record; copies pricing fields from the session so history never changes. */
@Entity @Table(name = "transactions") @Getter @Setter @NoArgsConstructor
public class Transaction {
    public enum PaymentStatus { PENDING, PAID, FAILED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 30) private String txnRef;
    @OneToOne(optional = false) @JoinColumn(name = "session_id", unique = true) private ChargingSession session;
    @Column(nullable = false) private double energyKwh;
    @Column(nullable = false) private double appliedRate;
    @Column(nullable = false) private double serviceFeePercent;
    @Column(nullable = false) private double energyCost;
    @Column(nullable = false) private double serviceFee;
    @Column(nullable = false) private double totalAmount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private PaymentStatus paymentStatus = PaymentStatus.PENDING;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime paidAt;
}
