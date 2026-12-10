package com.armazemautonomo;

import org.springframework.boot.SpringApplication;
import org.springframework.context.annotation.Bean;

import java.time.Clock;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ArmazemAutonomoApplication {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    public static void main(String[] args) {
        SpringApplication.run(ArmazemAutonomoApplication.class, args);
    }
}
