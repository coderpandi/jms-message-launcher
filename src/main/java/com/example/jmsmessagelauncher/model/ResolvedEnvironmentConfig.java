package com.example.jmsmessagelauncher.model;

public record ResolvedEnvironmentConfig(
        String name,
        String providerUrl,
        String jndiFactory,
        String jmsFactory,
        String username
) {
}
