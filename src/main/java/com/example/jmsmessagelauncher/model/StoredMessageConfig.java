package com.example.jmsmessagelauncher.model;

import java.util.List;

public record StoredMessageConfig(
        String name,
        String queueJndiName,
        String payloadFileName,
        List<HeaderProperty> defaultHeaders
) {
}
