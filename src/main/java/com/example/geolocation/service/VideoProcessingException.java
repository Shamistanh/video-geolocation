package com.example.geolocation.service;

/**
 * Raised for problems the user can act on (bad file, FFmpeg missing, AI call failed).
 */
public class VideoProcessingException extends RuntimeException {

    public VideoProcessingException(String message) {
        super(message);
    }

    public VideoProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
