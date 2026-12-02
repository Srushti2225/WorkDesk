package com.workdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@SpringBootApplication
public class WorkDeskApplication {
    public static void main(String[] args) {
        SpringApplication.run(WorkDeskApplication.class, args);
    }
}

@RestController
class HealthController {
    private final javax.sql.DataSource dataSource;

    HealthController(javax.sql.DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/actuator/health")
    Map<String, String> health() throws java.sql.SQLException {
        try (var connection = dataSource.getConnection()) {
            if (!connection.isValid(2)) {
                throw new java.sql.SQLException("Database health check failed");
            }
            return Map.of("status", "UP");
        }
    }
}
