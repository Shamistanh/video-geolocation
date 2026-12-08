package com.example.geolocation.service;

import com.example.geolocation.config.AppProperties;
import com.example.geolocation.dto.AnalysisResponse;
import com.example.geolocation.dto.ExtractedFrame;
import com.example.geolocation.dto.LocationAnalysis;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class VideoAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(VideoAnalysisService.class);
    private final FrameExtractionService frameExtractionService;
    private final GeolocationAiService geolocationAiService;
    private final int maxFramesForAi;

    public VideoAnalysisService(FrameExtractionService frameExtractionService,
                                GeolocationAiService geolocationAiService,
                                AppProperties properties) {
        this.frameExtractionService = frameExtractionService;
        this.geolocationAiService = geolocationAiService;
        this.maxFramesForAi = properties.ai().maxFrames();
    }

    public AnalysisResponse analyze(MultipartFile file, String lang) {
        validate(file);
        long start = System.currentTimeMillis();
        String jobId = UUID.randomUUID().toString();

        Path video = null;
        try {
            video = Files.createTempFile("upload-", ".mp4");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, video, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            List<ExtractedFrame> frames = frameExtractionService.extractFrames(video);

            Set<Integer> selected = selectEvenly(frames.size(), maxFramesForAi);
            List<ExtractedFrame> framesForAi = frames.stream().filter(f -> selected.contains(f.index())).toList();
            LocationAnalysis analysis = geolocationAiService.analyze(framesForAi, lang);

            long took = System.currentTimeMillis() - start;
            log.info("Job {} finished in {} ms: {} / {} ({})", jobId, took,
                    analysis.city(), analysis.country(), analysis.confidence());
            return new AnalysisResponse(analysis, took);

        } catch (IOException e) {
            throw new VideoProcessingException("Could not store the uploaded video: " + e.getMessage(), e);
        } finally {
            if (video != null) {
                try {
                    Files.deleteIfExists(video);
                } catch (IOException e) {
                    log.warn("Could not delete {}", video, e);
                }
            }
        }
    }

    private static void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new VideoProcessingException("Please choose an MP4 video to upload.");
        }
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("").toLowerCase();
        String type = Optional.ofNullable(file.getContentType()).orElse("");
        if (!name.endsWith(".mp4") && !type.equals("video/mp4")) {
            throw new VideoProcessingException("Only MP4 videos are supported.");
        }
    }

    /**
     * Picks at most {@code max} indexes spread evenly over [0, total).
     */
    static Set<Integer> selectEvenly(int total, int max) {
        Set<Integer> result = new TreeSet<>();
        if (total <= max) {
            for (int i = 0; i < total; i++) {
                result.add(i);
            }
            return result;
        }
        double step = (double) (total - 1) / (max - 1);
        List<Integer> picks = new ArrayList<>();
        for (int i = 0; i < max; i++) {
            picks.add((int) Math.round(i * step));
        }
        result.addAll(picks);
        return result;
    }
}
