package com.sentinelops;

import jakarta.annotation.PostConstruct;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * Entry point for the SentinelOps Real-Time Security Intelligence and Production Incident Response Platform.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class SentinelOpsApplication {

    @PostConstruct
    void configureUtcTimezone() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
        SpringApplication.run(SentinelOpsApplication.class, args);
    }
}
