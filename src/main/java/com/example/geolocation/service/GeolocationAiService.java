package com.example.geolocation.service;

import com.example.geolocation.dto.ExtractedFrame;
import com.example.geolocation.dto.LocationAnalysis;
import com.example.geolocation.dto.LocationAnalysis.Confidence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Sends the frames as image inputs to the multimodal model and maps the JSON answer
 * to {@link LocationAnalysis}.
 */
@Service
public class GeolocationAiService {

    private static final Logger log = LoggerFactory.getLogger(GeolocationAiService.class);

    private final ChatClient chatClient;

    public GeolocationAiService(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    public LocationAnalysis analyze(List<ExtractedFrame> frames, String lang) {
        List<Media> images = frames.stream()
                .map(f -> Media.builder()
                        .mimeType(MimeTypeUtils.IMAGE_JPEG)
                        .data(new ByteArrayResource(f.jpeg()))
                        .name("frame-" + f.index())
                        .build())
                .toList();

        String frameList = IntStream.range(0, frames.size())
                .mapToObj(i -> "image %d = t=%.0fs".formatted(i + 1, frames.get(i).timestampSeconds()))
                .collect(Collectors.joining(", "));

        String userPrompt = """
                The %d attached images are frames from one video, in chronological order (%s).

                Analyse all frames and identify:
                - possible city and country,
                - architectural characteristics,
                - visible street signs (transcribe exactly),
                - business names (transcribe exactly),
                - recognizable landmarks,
                - any other location clues.
                - respond in %s

                Then combine the evidence from all frames and give the most likely geographical location.
                Only give latitude/longitude if the evidence reliably identifies a specific place; otherwise null.
                """.formatted(frames.size(), frameList, lang);

        log.info("Sending {} frames to the AI model", images.size());
        LocationAnalysis result;
        try {
            result = chatClient.prompt()
                    .user(u -> u.text(userPrompt).media(images.toArray(Media[]::new)))
                    .call()
                    .entity(LocationAnalysis.class);
        } catch (Exception e) {
            log.error("AI analysis failed", e);
            throw new VideoProcessingException("AI analysis failed: " + rootMessage(e), e);
        }
        if (result == null) {
            throw new VideoProcessingException("The AI model returned an empty answer");
        }
        return sanitize(result);
    }

    /**
     * Server-side guard against invented coordinates: drop them when out of range
     * or when the model itself reports low/no confidence.
     */
    private LocationAnalysis sanitize(LocationAnalysis a) {
        if (a.confidence() == null) {
            a = new LocationAnalysis(a.country(), a.city(), a.possibleArea(), a.locationDescription(),
                    a.latitude(), a.longitude(), Confidence.NONE, a.explanation(),
                    a.architecturalCharacteristics(), a.streetSigns(), a.businessNames(), a.landmarks(),
                    a.otherClues(), a.alternativeLocations());
        }
        if (!a.hasCoordinates()) {
            return a.withoutCoordinates();
        }
        boolean inRange = Math.abs(a.latitude()) <= 90 && Math.abs(a.longitude()) <= 180;
        boolean nullIsland = a.latitude() == 0.0 && a.longitude() == 0.0;
        boolean weak = a.confidence() == Confidence.LOW || a.confidence() == Confidence.NONE;
        if (!inRange || nullIsland || weak) {
            log.info("Discarding coordinates ({}, {}) with confidence {}", a.latitude(), a.longitude(),
                    a.confidence().name().toLowerCase(Locale.ROOT));
            return a.withoutCoordinates();
        }
        return a;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
    }
}
