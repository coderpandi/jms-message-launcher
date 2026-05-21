package com.example.jmsmessagelauncher.model;

public record DefaultsConfig(
        String providerUrl,
        String jndiFactory,
        String jmsFactory,
        String messageSavePath
) {
}
