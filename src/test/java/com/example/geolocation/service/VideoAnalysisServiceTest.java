package com.example.geolocation.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class VideoAnalysisServiceTest {

    @Test
    void keepsAllFramesWhenUnderLimit() {
        assertThat(VideoAnalysisService.selectEvenly(5, 30)).containsExactly(0, 1, 2, 3, 4);
    }

    @Test
    void samplesEvenlyIncludingFirstAndLast() {
        Set<Integer> picked = VideoAnalysisService.selectEvenly(100, 10);
        assertThat(picked).hasSize(10).contains(0, 99);
    }
}
