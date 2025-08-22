package uzonlinecourseproject.projectfor.user;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "drivers")
public class Driver {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;


    private String firstName;


    private String lastName;

    @Column(name = "driverTel_chat_id")
    private Long driverTelChatId;

   /* @Column(name = "driverTel_user_name")
    private String driverTelUserName;*/


    @Column(unique = true)
    private String phoneNumber;


    private String license;


    private String carNumber;

    private String model;
    private String brand;
    private String color;


    @OneToOne
    @JoinColumn(name = "users_id")
    private User users;

    @Column(name = "createAt")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createAt;


}
