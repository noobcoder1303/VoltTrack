package com.volttrack.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity @Table(name = "activity_logs") @Getter @Setter @NoArgsConstructor
public class ActivityLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, length = 30) private String type;
    @Column(nullable = false, length = 300) private String message;
    @Column(length = 50) private String performedBy;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
}
