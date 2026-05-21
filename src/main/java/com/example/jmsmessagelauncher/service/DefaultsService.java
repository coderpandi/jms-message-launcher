package com.example.jmsmessagelauncher.service;

import com.example.jmsmessagelauncher.model.DefaultsConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

@Service
public class DefaultsService {

    private static final DefaultsConfig FALLBACK_DEFAULTS = new DefaultsConfig(
            "t3://localhost:7001",
            "weblogic.jndi.WLInitialContextFactory",
            "weblogic.jms.ConnectionFactory",
            "~/.jms-message-launcher/messages"
    );

    private final ObjectMapper objectMapper;
    private final Path primaryDefaultsFilePath;
    private final Path fallbackDefaultsFilePath;

    public DefaultsService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.primaryDefaultsFilePath = Path.of(System.getProperty("user.home"), ".jms-message-launcher", "defaults.json");
        this.fallbackDefaultsFilePath = Path.of(System.getProperty("user.dir"), ".jms-message-launcher", "defaults.json");
    }

    public DefaultsConfig getDefaults() {
        Path defaultsFilePath = getExistingDefaultsFilePath();
        if (defaultsFilePath == null) {
            return FALLBACK_DEFAULTS;
        }

        try {
            return objectMapper.readValue(defaultsFilePath.toFile(), DefaultsConfig.class);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read defaults from " + defaultsFilePath, exception);
        }
    }

    public DefaultsConfig saveDefaults(DefaultsConfig defaultsConfig) {
        DefaultsConfig validatedConfig = validate(defaultsConfig);
        resolveUserPath(validatedConfig.messageSavePath());

        try {
            writeDefaults(primaryDefaultsFilePath, validatedConfig);
            return validatedConfig;
        } catch (AccessDeniedException exception) {
            try {
                writeDefaults(fallbackDefaultsFilePath, validatedConfig);
                return validatedConfig;
            } catch (IOException fallbackException) {
                throw new IllegalStateException("Unable to save defaults.", fallbackException);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to save defaults.", exception);
        }
    }

    public Path resolveConfiguredPath(String rawPath) {
        return resolveUserPath(rawPath);
    }

    private DefaultsConfig validate(DefaultsConfig defaultsConfig) {
        if (defaultsConfig == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Defaults payload is required.");
        }

        String providerUrl = requireValue(defaultsConfig.providerUrl(), "Default PROVIDER_URL");
        String jndiFactory = requireValue(defaultsConfig.jndiFactory(), "Default JNDI_FACTORY");
        String jmsFactory = requireValue(defaultsConfig.jmsFactory(), "Default JMS_FACTORY");
        String messageSavePath = requireValue(defaultsConfig.messageSavePath(), "Message Save Path");

        return new DefaultsConfig(providerUrl, jndiFactory, jmsFactory, messageSavePath);
    }

    private String requireValue(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required.");
        }
        return value.trim();
    }

    private Path resolveUserPath(String rawPath) {
        String trimmedPath = rawPath.trim();
        Path homeDirectory = Path.of(System.getProperty("user.home"));

        try {
            if ("~".equals(trimmedPath)) {
                return homeDirectory;
            }

            if (trimmedPath.startsWith("~/") || trimmedPath.startsWith("~\\")) {
                String relativePath = trimmedPath.substring(2).replace('\\', '/');
                return homeDirectory.resolve(relativePath).normalize();
            }

            return Path.of(trimmedPath).toAbsolutePath().normalize();
        } catch (InvalidPathException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message Save Path is not a valid path.");
        }
    }

    private Path getExistingDefaultsFilePath() {
        if (Files.exists(primaryDefaultsFilePath)) {
            return primaryDefaultsFilePath;
        }
        if (Files.exists(fallbackDefaultsFilePath)) {
            return fallbackDefaultsFilePath;
        }
        return null;
    }

    private void writeDefaults(Path defaultsFilePath, DefaultsConfig defaultsConfig) throws IOException {
        Files.createDirectories(defaultsFilePath.getParent());
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(defaultsFilePath.toFile(), defaultsConfig);
    }
}
