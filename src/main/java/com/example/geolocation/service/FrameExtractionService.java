package com.example.geolocation.service;

import com.example.geolocation.config.AppProperties;
import com.example.geolocation.dto.ExtractedFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Runs the FFmpeg command line tool to pull one JPEG frame every N seconds out of a video.
 */
@Service
public class FrameExtractionService {

    private static final Logger log = LoggerFactory.getLogger(FrameExtractionService.class);

    private final AppProperties.Ffmpeg config;

    public FrameExtractionService(AppProperties properties) {
        this.config = properties.ffmpeg();
    }

    public List<ExtractedFrame> extractFrames(Path video) {
        Path outputDir = null;
        try {
            outputDir = Files.createTempDirectory("frames-");
            int interval = config.frameIntervalSeconds();

            // fps=1/N -> one frame every N seconds; scale down wide videos, keep aspect ratio (even height)
            String filter = "fps=1/%d,scale='min(%d,iw)':-2".formatted(interval, config.maxFrameWidth());
            List<String> command = List.of(
                    config.path(),
                    "-hide_banner", "-loglevel", "error",
                    "-i", video.toAbsolutePath().toString(),
                    "-vf", filter,
                    "-q:v", "3",
                    outputDir.resolve("frame_%05d.jpg").toString());

            log.info("Running FFmpeg: {}", String.join(" ", command));
            Path ffmpegLog = outputDir.resolve("ffmpeg.log");
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ffmpegLog.toFile())
                    .start();

            if (!process.waitFor(config.timeoutSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new VideoProcessingException("FFmpeg timed out after " + config.timeoutSeconds() + " seconds");
            }
            if (process.exitValue() != 0) {
                String details = Files.readString(ffmpegLog).strip();
                throw new VideoProcessingException("FFmpeg failed (exit code " + process.exitValue() + "): " + details);
            }

            List<ExtractedFrame> frames = new ArrayList<>();
            try (Stream<Path> files = Files.list(outputDir)) {
                List<Path> jpgs = files.filter(p -> p.getFileName().toString().endsWith(".jpg")).sorted().toList();
                for (int i = 0; i < jpgs.size(); i++) {
                    frames.add(new ExtractedFrame(i, (double) i * interval, Files.readAllBytes(jpgs.get(i))));
                }
            }
            if (frames.isEmpty()) {
                throw new VideoProcessingException("No frames could be extracted. Is the file a valid MP4 video?");
            }
            log.info("Extracted {} frames from {}", frames.size(), video.getFileName());
            return frames;

        } catch (IOException e) {
            throw new VideoProcessingException(
                    "Could not run FFmpeg at '" + config.path() + "'. Install FFmpeg or set FFMPEG_PATH. (" + e.getMessage() + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VideoProcessingException("Frame extraction was interrupted", e);
        } finally {
            deleteQuietly(outputDir);
        }
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try {
            FileSystemUtils.deleteRecursively(dir);
        } catch (IOException e) {
            log.warn("Could not delete temp dir {}", dir, e);
        }
    }
}
