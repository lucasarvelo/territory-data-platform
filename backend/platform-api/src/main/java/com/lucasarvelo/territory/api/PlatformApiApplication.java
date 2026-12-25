package com.lucasarvelo.territory.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Territory Data Platform REST API + standalone pipeline runner + SPA host. */
@SpringBootApplication(scanBasePackages = "com.lucasarvelo.territory")
public class PlatformApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlatformApiApplication.class, args);
    }
}
