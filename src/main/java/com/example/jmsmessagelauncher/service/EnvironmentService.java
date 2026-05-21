package com.example.jmsmessagelauncher.service;

import com.example.jmsmessagelauncher.model.DefaultsConfig;
import com.example.jmsmessagelauncher.model.EnvironmentConfig;
import com.example.jmsmessagelauncher.model.ResolvedEnvironmentConfig;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class EnvironmentService {

    private static final List<EnvironmentConfig> FALLBACK_ENVIRONMENTS = List.of(
            new EnvironmentConfig(
                    "Local Sandbox",
                    "",
                    "",
                    "",
                    "weblogic",
                    "welcome1"
            ),
            new EnvironmentConfig(
                    "QA Shared",
                    "t3://qa-apps.internal:7001",
                    "",
                    "",
                    "qa_sender",
                    "qa_sender_pw"
            ),
            new EnvironmentConfig(
                    "Partner Sim",
                    "t3://partner-sim.internal:8001",
                    "weblogic.jndi.WLInitialContextFactory",
                    "jms/PartnerConnectionFactory",
                    "partner_user",
                    "partner_pw"
            )
    );

    private final ObjectMapper objectMapper;
    private final DefaultsService defaultsService;
    private final Path primaryEnvironmentsFilePath;
    private final Path fallbackEnvironmentsFilePath;

    public EnvironmentService(ObjectMapper objectMapper, DefaultsService defaultsService) {
        this.objectMapper = objectMapper;
        this.defaultsService = defaultsService;
        this.primaryEnvironmentsFilePath = Path.of(System.getProperty("user.home"), ".jms-message-launcher", "environments.json");
        this.fallbackEnvironmentsFilePath = Path.of(System.getProperty("user.dir"), ".jms-message-launcher", "environments.json");
    }

    public List<EnvironmentConfig> getEnvironments() {
        return new ArrayList<>(loadEnvironmentMap().values());
    }

    public EnvironmentConfig getEnvironment(String name) {
        EnvironmentConfig environment = loadEnvironmentMap().get(name);
        if (environment == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Environment not found: " + name);
        }
        return environment;
    }

    public ResolvedEnvironmentConfig getResolvedEnvironment(String name) {
        EnvironmentConfig environment = getEnvironment(name);
        DefaultsConfig defaults = defaultsService.getDefaults();
        return new ResolvedEnvironmentConfig(
                environment.name(),
                firstNonBlank(environment.providerUrl(), defaults.providerUrl()),
                firstNonBlank(environment.jndiFactory(), defaults.jndiFactory()),
                firstNonBlank(environment.jmsFactory(), defaults.jmsFactory()),
                environment.username()
        );
    }

    public EnvironmentConfig createEnvironment(EnvironmentConfig environmentConfig) {
        EnvironmentConfig validatedConfig = validate(environmentConfig);
        Map<String, EnvironmentConfig> environments = loadEnvironmentMap();

        if (environments.containsKey(validatedConfig.name())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An environment with that name already exists.");
        }

        environments.put(validatedConfig.name(), validatedConfig);
        saveEnvironmentMap(environments);
        return validatedConfig;
    }

    public EnvironmentConfig updateEnvironment(String existingName, EnvironmentConfig environmentConfig) {
        EnvironmentConfig validatedConfig = validate(environmentConfig);
        Map<String, EnvironmentConfig> environments = loadEnvironmentMap();

        if (!environments.containsKey(existingName)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Environment not found: " + existingName);
        }

        if (!existingName.equals(validatedConfig.name()) && environments.containsKey(validatedConfig.name())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An environment with that name already exists.");
        }

        Map<String, EnvironmentConfig> updatedEnvironments = new LinkedHashMap<>();
        for (Map.Entry<String, EnvironmentConfig> entry : environments.entrySet()) {
            if (entry.getKey().equals(existingName)) {
                updatedEnvironments.put(validatedConfig.name(), validatedConfig);
            } else {
                updatedEnvironments.put(entry.getKey(), entry.getValue());
            }
        }

        saveEnvironmentMap(updatedEnvironments);
        return validatedConfig;
    }

    public void deleteEnvironment(String name) {
        Map<String, EnvironmentConfig> environments = loadEnvironmentMap();
        if (environments.remove(name) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Environment not found: " + name);
        }
        saveEnvironmentMap(environments);
    }

    private EnvironmentConfig validate(EnvironmentConfig environmentConfig) {
        if (environmentConfig == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Environment payload is required.");
        }

        String name = requireValue(environmentConfig.name(), "Name");

        return new EnvironmentConfig(
                name,
                normalizeOptional(environmentConfig.providerUrl()),
                normalizeOptional(environmentConfig.jndiFactory()),
                normalizeOptional(environmentConfig.jmsFactory()),
                normalizeOptional(environmentConfig.username()),
                normalizeOptional(environmentConfig.password())
        );
    }

    private String requireValue(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required.");
        }
        return value.trim();
    }

    private String normalizeOptional(String value) {
        return value == null ? "" : value.trim();
    }

    private String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private Map<String, EnvironmentConfig> loadEnvironmentMap() {
        Path environmentsFilePath = getExistingEnvironmentsFilePath();
        if (environmentsFilePath == null) {
            return toEnvironmentMap(FALLBACK_ENVIRONMENTS);
        }

        try {
            List<EnvironmentConfig> storedEnvironments = objectMapper.readValue(
                    environmentsFilePath.toFile(),
                    new TypeReference<List<EnvironmentConfig>>() {
                    }
            );
            return toEnvironmentMap(storedEnvironments);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read environments from " + environmentsFilePath, exception);
        }
    }

    private void saveEnvironmentMap(Map<String, EnvironmentConfig> environments) {
        List<EnvironmentConfig> environmentList = new ArrayList<>(environments.values());

        try {
            writeEnvironments(primaryEnvironmentsFilePath, environmentList);
        } catch (IOException exception) {
            try {
                writeEnvironments(fallbackEnvironmentsFilePath, environmentList);
            } catch (IOException fallbackException) {
                throw new IllegalStateException("Unable to save environments.", fallbackException);
            }
        }
    }

    private Path getExistingEnvironmentsFilePath() {
        if (Files.exists(primaryEnvironmentsFilePath)) {
            return primaryEnvironmentsFilePath;
        }
        if (Files.exists(fallbackEnvironmentsFilePath)) {
            return fallbackEnvironmentsFilePath;
        }
        return null;
    }

    private Map<String, EnvironmentConfig> toEnvironmentMap(List<EnvironmentConfig> environments) {
        Map<String, EnvironmentConfig> environmentMap = new LinkedHashMap<>();
        for (EnvironmentConfig environment : environments) {
            environmentMap.put(environment.name(), environment);
        }
        return environmentMap;
    }

    private void writeEnvironments(Path environmentsFilePath, List<EnvironmentConfig> environments) throws IOException {
        Files.createDirectories(environmentsFilePath.getParent());
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(environmentsFilePath.toFile(), environments);
    }
}
