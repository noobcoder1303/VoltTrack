package com.volttrack.repository;
import com.volttrack.entity.Tariff;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TariffRepository extends JpaRepository<Tariff, Long> {
    Optional<Tariff> findFirstByActiveTrueOrderByCreatedAtDesc();
    List<Tariff> findAllByOrderByCreatedAtDesc();
}
