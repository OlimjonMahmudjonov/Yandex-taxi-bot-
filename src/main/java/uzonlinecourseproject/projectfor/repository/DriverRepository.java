package uzonlinecourseproject.projectfor.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import uzonlinecourseproject.projectfor.user.Driver;

import java.util.Optional;

public interface DriverRepository extends JpaRepository<Driver, Long> {
    Optional<Driver> findByDriverTelChatId(Long driverTelChatId);

    Optional<Driver> findByPhoneNumber(String phoneNumber);

    Optional<Driver> findByCarNumber(String carNumber);
}