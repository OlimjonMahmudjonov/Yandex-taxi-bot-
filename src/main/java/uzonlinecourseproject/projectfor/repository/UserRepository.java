package uzonlinecourseproject.projectfor.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import uzonlinecourseproject.projectfor.user.User;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUserTelChatId(Long userTelChatId);

    Optional<User> findByPhoneNumber(String phoneNumber);


}