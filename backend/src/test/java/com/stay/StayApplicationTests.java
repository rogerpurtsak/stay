package com.stay;

import com.stay.integration.SharedPostgresProps;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Default configuration (mock provider) boots against a throw-away Postgres: no local DB or env needed. */
@SpringBootTest
class StayApplicationTests {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "mock");   // independent of any STAY_PROVIDER in the developer's shell
    }

    @Test
    void contextLoads() {
    }
}
