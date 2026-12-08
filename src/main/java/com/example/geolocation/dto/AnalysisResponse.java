package com.example.geolocation.dto;

/**
 * JSON returned by POST /api/videos/analyze.
 */
public record AnalysisResponse(
        LocationAnalysis analysis,
        long processingMillis
) {
}
