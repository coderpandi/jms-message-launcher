package com.example.jmsmessagelauncher.model;

public record SendMessageResponse(
        boolean success,
        String message,
        String environmentName,
        String messageName,
        String queueJndiName,
        String payloadFileName,
        String correlationId
) {
}
