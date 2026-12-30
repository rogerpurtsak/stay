package com.stay.integration;

import org.springframework.test.context.DynamicPropertyRegistry;

/** Public bridge so tests outside this package can wire the shared container. */
public final class SharedPostgresProps {

    private SharedPostgresProps() {}

    public static void register(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", SharedPostgres.INSTANCE::getJdbcUrl);
        r.add("spring.datasource.username", SharedPostgres.INSTANCE::getUsername);
        r.add("spring.datasource.password", SharedPostgres.INSTANCE::getPassword);
        r.add("jwt.secret", () -> "integration-test-secret-integration-test-secret");
    }
}
