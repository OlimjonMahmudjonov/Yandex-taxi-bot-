package uzonlinecourseproject.projectfor.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import uzonlinecourseproject.projectfor.driver.Order;
import uzonlinecourseproject.projectfor.enums.Payments;
import uzonlinecourseproject.projectfor.user.Driver;


import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findByDriverAndPayment(Driver driver, Payments payments);

    List<Order> findByPassengerId(Long id);

    List<Order> findByDriverId(Long id);

    List<Order> findByPayment(Payments payments);
}