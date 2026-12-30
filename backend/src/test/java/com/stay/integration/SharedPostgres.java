package com.stay.integration;

import org.testcontainers.containers.PostgreSQLContainer;

/** One throw-away Postgres per test JVM, shared by every integration test class. */
final class SharedPostgres {

    static final PostgreSQLContainer<?> INSTANCE = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        INSTANCE.start();
    }

    private SharedPostgres() {}
}
