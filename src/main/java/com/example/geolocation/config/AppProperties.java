package com.example.geolocation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed view of the "app.*" settings in application.properties.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Ffmpeg ffmpeg, Ai ai, GoogleMaps googleMaps) {

    public record Ffmpeg(String path, int frameIntervalSeconds, int maxFrameWidth, int timeoutSeconds) {
    }

    public record Ai(int maxFrames) {
    }

    public record GoogleMaps(String apiKey, String mapId) {
        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }
    }
}
