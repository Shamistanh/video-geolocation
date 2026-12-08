package com.example.geolocation.dto;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

/**
 * Structured answer produced by the AI model. Spring AI derives the JSON schema
 * sent to the model from this record.
 */
public record LocationAnalysis(
        @JsonPropertyDescription("Most likely country, or null if unknown")
        String country,

        @JsonPropertyDescription("Most likely city, or null if unknown")
        String city,

        @JsonPropertyDescription("Possible district, neighbourhood, street or area, or null if unknown")
        String possibleArea,

        @JsonPropertyDescription("Short description of the place seen in the video")
        String locationDescription,

        @JsonPropertyDescription("Latitude in decimal degrees ONLY if reliable evidence pins a specific place, otherwise null")
        Double latitude,

        @JsonPropertyDescription("Longitude in decimal degrees ONLY if reliable evidence pins a specific place, otherwise null")
        Double longitude,

        @JsonPropertyDescription("Overall confidence: HIGH, MEDIUM, LOW or NONE")
        Confidence confidence,

        @JsonPropertyDescription("Step-by-step explanation of how the evidence from the frames leads to the prediction, including what is uncertain")
        String explanation,

        @JsonPropertyDescription("Observed architectural characteristics")
        List<String> architecturalCharacteristics,

        @JsonPropertyDescription("Street signs and road signs exactly as read (mark unreadable parts)")
        List<String> streetSigns,

        @JsonPropertyDescription("Business or brand names exactly as read")
        List<String> businessNames,

        @JsonPropertyDescription("Recognizable landmarks")
        List<String> landmarks,

        @JsonPropertyDescription("Other clues: language/script, driving side, licence plates, vegetation, climate, etc.")
        List<String> otherClues,

        @JsonPropertyDescription("Other plausible locations that could not be ruled out")
        List<String> alternativeLocations
) {

    public enum Confidence { HIGH, MEDIUM, LOW, NONE }

    public boolean hasCoordinates() {
        return latitude != null && longitude != null;
    }

    /** Returns a copy without coordinates. */
    public LocationAnalysis withoutCoordinates() {
        return new LocationAnalysis(country, city, possibleArea, locationDescription, null, null,
                confidence, explanation, architecturalCharacteristics, streetSigns, businessNames,
                landmarks, otherClues, alternativeLocations);
    }
}
