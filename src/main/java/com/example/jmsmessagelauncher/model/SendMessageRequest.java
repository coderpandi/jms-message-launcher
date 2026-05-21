package com.example.jmsmessagelauncher.model;

import java.util.List;

public record SendMessageRequest(
        String environmentName,
        String messageName,
        String providerUrl,
        String jndiFactory,
        String jmsFactory,
        String queueJndiName,
        String payloadFileName,
        String correlationId,
        List<HeaderProperty> headers,
        String messageBody
) {
}
