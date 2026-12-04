package fr.uca.dons;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PlateformeDonsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlateformeDonsApplication.class, args);
    }
}
