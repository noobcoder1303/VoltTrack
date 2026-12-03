package com.volttrack.repository;
import com.volttrack.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface VehicleRepository extends JpaRepository<Vehicle, Long> {
    boolean existsByRegistrationNumberIgnoreCase(String reg);
    boolean existsByRegistrationNumberIgnoreCaseAndIdNot(String reg, Long id);
    List<Vehicle> findAllByOrderByRegistrationNumberAsc();
}
