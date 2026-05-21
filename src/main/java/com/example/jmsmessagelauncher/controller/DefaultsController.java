package com.example.jmsmessagelauncher.controller;

import com.example.jmsmessagelauncher.model.DefaultsConfig;
import com.example.jmsmessagelauncher.model.PlaceholderResponse;
import com.example.jmsmessagelauncher.service.DefaultsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/defaults")
public class DefaultsController {

    private final DefaultsService defaultsService;

    public DefaultsController(DefaultsService defaultsService) {
        this.defaultsService = defaultsService;
    }

    @GetMapping
    public DefaultsConfig getDefaults() {
        return defaultsService.getDefaults();
    }

    @PostMapping
    public PlaceholderResponse saveDefaults(@RequestBody DefaultsConfig defaultsConfig) {
        defaultsService.saveDefaults(defaultsConfig);
        return new PlaceholderResponse(true, "Defaults saved successfully.");
    }
}
