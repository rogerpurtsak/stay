package com.stay.provider.liteapi;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LiteApiPropertiesTest {

    private static LiteApiProperties with(String key, String baseUrl) {
        return new LiteApiProperties(key, baseUrl, "EUR", "EE", 40, 3000, 8, 15000, 20000, 1, 2000, 4, 2, 5, 300, 5);
    }

    @Test
    void sandboxModeRequiresKey() {
        assertThatThrownBy(() -> with("", LiteApiProperties.DEFAULT_BASE_URL).validateForSandbox())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("LITEAPI_SANDBOX_KEY");
        assertThatThrownBy(() -> with(null, LiteApiProperties.DEFAULT_BASE_URL).validateForSandbox())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void acceptsDefaultAndLoopbackBaseUrlOnly() {
        assertThatCode(() -> with("k", LiteApiProperties.DEFAULT_BASE_URL).validateForSandbox()).doesNotThrowAnyException();
        assertThatCode(() -> with("k", "http://localhost:9999/v3.0").validateForSandbox()).doesNotThrowAnyException();
        assertThatCode(() -> with("k", "http://127.0.0.1:9999").validateForSandbox()).doesNotThrowAnyException();
        assertThatThrownBy(() -> with("k", "https://evil.example.com/v3.0").validateForSandbox())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("loopback");
        assertThatThrownBy(() -> with("k", "https://api.liteapi.travel.evil.com/v3.0").validateForSandbox())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void toStringNeverContainsTheKey() {
        assertThat(with("super-secret-key", LiteApiProperties.DEFAULT_BASE_URL).toString())
                .doesNotContain("super-secret-key").contains("redacted");
    }
}
