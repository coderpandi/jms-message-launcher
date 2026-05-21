package com.example.jmsmessagelauncher.model;

public record EnvironmentConfig(
        String name,
        String providerUrl,
        String jndiFactory,
        String jmsFactory,
        String username,
        String password
) {
}
