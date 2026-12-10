package com.tiniri.mmo.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "tiniri")
public record TiniriProperties(String mapsDir, String tokenSecret) {
}
