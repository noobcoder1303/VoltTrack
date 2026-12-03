package com.volttrack.repository;
import com.volttrack.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface SessionRepository extends JpaRepository<ChargingSession, Long> {
    List<ChargingSession> findAllByOrderByStartTimeDesc();
    List<ChargingSession> findByStatusOrderByStartTimeDesc(ChargingSession.Status status);
    List<ChargingSession> findByVehicleOrderByStartTimeDesc(Vehicle vehicle);
    List<ChargingSession> findTop5ByOrderByStartTimeDesc();
    boolean existsByVehicleAndStatus(Vehicle vehicle, ChargingSession.Status status);
    boolean existsByStationAndStatus(Station station, ChargingSession.Status status);
    boolean existsByVehicle(Vehicle vehicle);
}
