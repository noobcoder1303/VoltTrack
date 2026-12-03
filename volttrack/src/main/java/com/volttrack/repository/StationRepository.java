package com.volttrack.repository;
import com.volttrack.entity.Station;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface StationRepository extends JpaRepository<Station, Long> {
    boolean existsByStationCodeIgnoreCase(String code);
    List<Station> findByActiveTrueOrderByStationCodeAsc();
    long countByActiveTrue();
    long countByActiveTrueAndStatus(Station.Status status);
}
