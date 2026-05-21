package com.example.jmsmessagelauncher.service;

import com.example.jmsmessagelauncher.model.HeaderProperty;
import com.example.jmsmessagelauncher.model.MessageConfig;
import com.example.jmsmessagelauncher.model.StoredMessageConfig;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MessageService {

    private static final List<MessageConfig> FALLBACK_MESSAGES = List.of(
            new MessageConfig(
                    "Create Order",
                    "jms/queue/CreateOrder",
                    "CreateOrder.xml",
                    List.of(
                            new HeaderProperty("eventType", "CREATE_ORDER"),
                            new HeaderProperty("sourceSystem", "OMS")
                    ),
                    """
                    <CreateOrderRequest>
                      <orderNumber>100200300</orderNumber>
                      <customerId>CUST-1001</customerId>
                      <status>NEW</status>
                    </CreateOrderRequest>
                    """
            ),
            new MessageConfig(
                    "Cancel Order",
                    "jms/queue/CancelOrder",
                    "CancelOrder.xml",
                    List.of(
                            new HeaderProperty("eventType", "CANCEL_ORDER"),
                            new HeaderProperty("reasonCode", "CUSTOMER_REQUEST")
                    ),
                    """
                    <CancelOrderRequest>
                      <orderNumber>100200300</orderNumber>
                      <cancelReason>Customer requested cancellation.</cancelReason>
                    </CancelOrderRequest>
                    """
            ),
            new MessageConfig(
                    "Update Order",
                    "jms/queue/UpdateOrder",
                    "UpdateOrder.xml",
                    List.of(
                            new HeaderProperty("eventType", "UPDATE_ORDER"),
                            new HeaderProperty("priority", "NORMAL")
                    ),
                    """
                    <UpdateOrderRequest>
                      <orderNumber>100200300</orderNumber>
                      <shipmentMethod>GROUND</shipmentMethod>
                      <note>Address verification completed.</note>
                    </UpdateOrderRequest>
                    """
            )
    );

    private final ObjectMapper objectMapper;
    private final DefaultsService defaultsService;
    private final Path primaryMessagesFilePath;
    private final Path fallbackMessagesFilePath;
    private final Path fallbackMessageBodyDirectory;

    public MessageService(ObjectMapper objectMapper, DefaultsService defaultsService) {
        this.objectMapper = objectMapper;
        this.defaultsService = defaultsService;
        this.primaryMessagesFilePath = Path.of(System.getProperty("user.home"), ".jms-message-launcher", "messages.json");
        this.fallbackMessagesFilePath = Path.of(System.getProperty("user.dir"), ".jms-message-launcher", "messages.json");
        this.fallbackMessageBodyDirectory = Path.of(System.getProperty("user.dir"), ".jms-message-launcher", "messages");
    }

    public List<MessageConfig> getMessages() {
        return new ArrayList<>(loadMessageMap().values());
    }

    public MessageConfig getMessage(String name) {
        MessageConfig message = loadMessageMap().get(name);
        if (message == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found: " + name);
        }
        return message;
    }

    public MessageConfig createMessage(MessageConfig messageConfig) {
        MessageConfig validatedConfig = validate(messageConfig);
        Map<String, MessageConfig> messages = loadMessageMap();

        if (messages.containsKey(validatedConfig.name())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A message with that name already exists.");
        }

        ensureUniquePayloadFileName(validatedConfig, messages, null);

        Map<String, MessageConfig> updatedMessages = new LinkedHashMap<>(messages);
        updatedMessages.put(validatedConfig.name(), validatedConfig);
        saveMessages(updatedMessages, messages);
        return validatedConfig;
    }

    public MessageConfig updateMessage(String existingName, MessageConfig messageConfig) {
        MessageConfig validatedConfig = validate(messageConfig);
        Map<String, MessageConfig> messages = loadMessageMap();

        if (!messages.containsKey(existingName)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found: " + existingName);
        }

        if (!existingName.equals(validatedConfig.name()) && messages.containsKey(validatedConfig.name())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A message with that name already exists.");
        }

        ensureUniquePayloadFileName(validatedConfig, messages, existingName);

        Map<String, MessageConfig> updatedMessages = new LinkedHashMap<>();
        for (Map.Entry<String, MessageConfig> entry : messages.entrySet()) {
            if (entry.getKey().equals(existingName)) {
                updatedMessages.put(validatedConfig.name(), validatedConfig);
            } else {
                updatedMessages.put(entry.getKey(), entry.getValue());
            }
        }

        saveMessages(updatedMessages, messages);
        return validatedConfig;
    }

    public void deleteMessage(String name) {
        Map<String, MessageConfig> messages = loadMessageMap();
        if (messages.remove(name) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found: " + name);
        }
        saveMessages(messages, loadMessageMap());
    }

    private MessageConfig validate(MessageConfig messageConfig) {
        if (messageConfig == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message payload is required.");
        }

        String name = requireValue(messageConfig.name(), "Message Name");
        String queueJndiName = requireValue(messageConfig.queueJndiName(), "Queue JNDI Name");
        String payloadFileName = requireValue(messageConfig.payloadFileName(), "Payload File Name");
        List<HeaderProperty> headers = normalizeHeaders(messageConfig.defaultHeaders());
        String messageBody = messageConfig.defaultMessageBody() == null ? "" : messageConfig.defaultMessageBody();

        return new MessageConfig(name, queueJndiName, payloadFileName, headers, messageBody);
    }

    private String requireValue(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, fieldName + " is required.");
        }
        return value.trim();
    }

    private List<HeaderProperty> normalizeHeaders(List<HeaderProperty> headers) {
        if (headers == null) {
            return List.of();
        }

        List<HeaderProperty> normalizedHeaders = new ArrayList<>();
        for (HeaderProperty header : headers) {
            if (header == null) {
                continue;
            }

            String key = header.key() == null ? "" : header.key().trim();
            String value = header.value() == null ? "" : header.value().trim();

            if (!key.isEmpty() || !value.isEmpty()) {
                normalizedHeaders.add(new HeaderProperty(key, value));
            }
        }

        return normalizedHeaders;
    }

    private void ensureUniquePayloadFileName(MessageConfig candidate, Map<String, MessageConfig> messages, String ignoredName) {
        for (Map.Entry<String, MessageConfig> entry : messages.entrySet()) {
            if (entry.getKey().equals(ignoredName)) {
                continue;
            }

            if (entry.getValue().payloadFileName().equalsIgnoreCase(candidate.payloadFileName())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A message with that payload file name already exists.");
            }
        }
    }

    private Map<String, MessageConfig> loadMessageMap() {
        Path messagesFilePath = getExistingMessagesFilePath();
        if (messagesFilePath == null) {
            return toMessageMap(FALLBACK_MESSAGES);
        }

        try {
            List<StoredMessageConfig> storedMessages = objectMapper.readValue(
                    messagesFilePath.toFile(),
                    new TypeReference<List<StoredMessageConfig>>() {
                    }
            );

            Path bodyDirectory = getExistingMessageBodyDirectory();
            Map<String, MessageConfig> messages = new LinkedHashMap<>();

            for (StoredMessageConfig storedMessage : storedMessages) {
                String messageBody = readMessageBody(bodyDirectory, storedMessage.payloadFileName());
                messages.put(
                        storedMessage.name(),
                        new MessageConfig(
                                storedMessage.name(),
                                storedMessage.queueJndiName(),
                                storedMessage.payloadFileName(),
                                storedMessage.defaultHeaders() == null ? List.of() : storedMessage.defaultHeaders(),
                                messageBody
                        )
                );
            }

            return messages;
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read messages from " + messagesFilePath, exception);
        }
    }

    private void saveMessages(Map<String, MessageConfig> updatedMessages, Map<String, MessageConfig> previousMessages) {
        List<StoredMessageConfig> storedMessages = new ArrayList<>();
        for (MessageConfig message : updatedMessages.values()) {
            storedMessages.add(
                    new StoredMessageConfig(
                            message.name(),
                            message.queueJndiName(),
                            message.payloadFileName(),
                            message.defaultHeaders()
                    )
            );
        }

        Path primaryBodyDirectory = defaultsService.resolveConfiguredPath(defaultsService.getDefaults().messageSavePath());

        try {
            writeMessages(primaryMessagesFilePath, storedMessages, primaryBodyDirectory, updatedMessages, previousMessages);
        } catch (IOException exception) {
            try {
                writeMessages(fallbackMessagesFilePath, storedMessages, fallbackMessageBodyDirectory, updatedMessages, previousMessages);
            } catch (IOException fallbackException) {
                throw new IllegalStateException("Unable to save messages.", fallbackException);
            }
        }
    }

    private void writeMessages(
            Path messagesFilePath,
            List<StoredMessageConfig> storedMessages,
            Path bodyDirectory,
            Map<String, MessageConfig> updatedMessages,
            Map<String, MessageConfig> previousMessages
    ) throws IOException {
        Files.createDirectories(messagesFilePath.getParent());
        Files.createDirectories(bodyDirectory);

        Set<String> updatedPayloadFiles = new LinkedHashSet<>();
        for (MessageConfig message : updatedMessages.values()) {
            updatedPayloadFiles.add(message.payloadFileName());
            Files.writeString(
                    bodyDirectory.resolve(message.payloadFileName()),
                    message.defaultMessageBody(),
                    StandardCharsets.UTF_8
            );
        }

        for (MessageConfig previousMessage : previousMessages.values()) {
            if (!updatedPayloadFiles.contains(previousMessage.payloadFileName())) {
                Files.deleteIfExists(bodyDirectory.resolve(previousMessage.payloadFileName()));
            }
        }

        objectMapper.writerWithDefaultPrettyPrinter().writeValue(messagesFilePath.toFile(), storedMessages);
    }

    private Path getExistingMessagesFilePath() {
        if (Files.exists(primaryMessagesFilePath)) {
            return primaryMessagesFilePath;
        }
        if (Files.exists(fallbackMessagesFilePath)) {
            return fallbackMessagesFilePath;
        }
        return null;
    }

    private Path getExistingMessageBodyDirectory() {
        Path primaryBodyDirectory = defaultsService.resolveConfiguredPath(defaultsService.getDefaults().messageSavePath());
        if (Files.exists(primaryBodyDirectory)) {
            return primaryBodyDirectory;
        }
        if (Files.exists(fallbackMessageBodyDirectory)) {
            return fallbackMessageBodyDirectory;
        }
        return primaryBodyDirectory;
    }

    private String readMessageBody(Path bodyDirectory, String payloadFileName) throws IOException {
        Path primaryPath = bodyDirectory.resolve(payloadFileName);
        if (Files.exists(primaryPath)) {
            return Files.readString(primaryPath, StandardCharsets.UTF_8);
        }

        Path fallbackPath = fallbackMessageBodyDirectory.resolve(payloadFileName);
        if (Files.exists(fallbackPath)) {
            return Files.readString(fallbackPath, StandardCharsets.UTF_8);
        }

        return "";
    }

    private Map<String, MessageConfig> toMessageMap(List<MessageConfig> messages) {
        Map<String, MessageConfig> messageMap = new LinkedHashMap<>();
        for (MessageConfig message : messages) {
            messageMap.put(message.name(), message);
        }
        return messageMap;
    }
}
