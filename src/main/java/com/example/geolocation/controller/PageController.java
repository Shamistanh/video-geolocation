package com.example.geolocation.controller;

import com.example.geolocation.config.AppProperties;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {

    private final AppProperties properties;

    public PageController(AppProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("mapsEnabled", properties.googleMaps().enabled());
        model.addAttribute("mapsApiKey", properties.googleMaps().apiKey());
        model.addAttribute("mapId", properties.googleMaps().mapId());
        model.addAttribute("frameInterval", properties.ffmpeg().frameIntervalSeconds());
        return "index";
    }
}
