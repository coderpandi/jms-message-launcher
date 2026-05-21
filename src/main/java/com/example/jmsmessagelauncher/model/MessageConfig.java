package com.example.jmsmessagelauncher.model;

import java.util.List;

public record MessageConfig(
        String name,
        String queueJndiName,
        String payloadFileName,
        List<HeaderProperty> defaultHeaders,
        String defaultMessageBody
) {
}
