package com.example.geolocation.dto;

/**
 * One JPEG frame taken from the video.
 */
public record ExtractedFrame(int index, double timestampSeconds, byte[] jpeg) {
}
