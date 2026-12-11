package com.example.text.stats;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;

@SpringBootApplication
public class StatsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(StatsServiceApplication.class, args);
    }

    /** A bean rather than Clock.systemUTC() inside StatsService, so tests can replace it with a controllable clock. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
