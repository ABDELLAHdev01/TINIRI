package com.tiniri.mmo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TiniriApplication {

    public static void main(String[] args) {
        SpringApplication.run(TiniriApplication.class, args);
    }
}
