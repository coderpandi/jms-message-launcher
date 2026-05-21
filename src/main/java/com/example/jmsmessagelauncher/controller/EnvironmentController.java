package com.example.jmsmessagelauncher.controller;

import com.example.jmsmessagelauncher.model.EnvironmentConfig;
import com.example.jmsmessagelauncher.model.PlaceholderResponse;
import com.example.jmsmessagelauncher.model.ResolvedEnvironmentConfig;
import com.example.jmsmessagelauncher.service.EnvironmentService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/environments")
public class EnvironmentController {

    private final EnvironmentService environmentService;

    public EnvironmentController(EnvironmentService environmentService) {
        this.environmentService = environmentService;
    }

    @GetMapping
    public List<EnvironmentConfig> getEnvironments() {
        return environmentService.getEnvironments();
    }

    @GetMapping("/{name}/resolved")
    public ResolvedEnvironmentConfig getResolvedEnvironment(@PathVariable String name) {
        return environmentService.getResolvedEnvironment(name);
    }

    @PostMapping
    public PlaceholderResponse createEnvironment(@RequestBody EnvironmentConfig environmentConfig) {
        EnvironmentConfig savedEnvironment = environmentService.createEnvironment(environmentConfig);
        return new PlaceholderResponse(true, "Environment \"" + savedEnvironment.name() + "\" added successfully.");
    }

    @PutMapping("/{name}")
    public PlaceholderResponse updateEnvironment(@PathVariable String name, @RequestBody EnvironmentConfig environmentConfig) {
        EnvironmentConfig savedEnvironment = environmentService.updateEnvironment(name, environmentConfig);
        return new PlaceholderResponse(true, "Environment \"" + savedEnvironment.name() + "\" saved successfully.");
    }

    @DeleteMapping("/{name}")
    public PlaceholderResponse deleteEnvironment(@PathVariable String name) {
        environmentService.deleteEnvironment(name);
        return new PlaceholderResponse(true, "Environment \"" + name + "\" deleted successfully.");
    }
}
