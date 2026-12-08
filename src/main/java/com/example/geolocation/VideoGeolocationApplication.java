package com.example.geolocation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class VideoGeolocationApplication {

    public static void main(String[] args) {
        SpringApplication.run(VideoGeolocationApplication.class, args);
    }
}
