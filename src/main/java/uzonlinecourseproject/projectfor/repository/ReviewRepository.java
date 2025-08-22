package uzonlinecourseproject.projectfor.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import uzonlinecourseproject.projectfor.driver.Review;

import java.util.List;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    List<Review> findByDriverId(Long driverId);
}