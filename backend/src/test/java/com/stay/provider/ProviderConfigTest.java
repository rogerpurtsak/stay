package com.stay.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.liteapi.LiteApiAccommodationProvider;
import com.stay.provider.mock.MockAccommodationProvider;
import com.stay.stays.StayRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** Provider selection and fail-fast configuration, without a database. */
class ProviderConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ProviderConfig.class)
            .withBean(StayRepository.class, () -> Mockito.mock(StayRepository.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withPropertyValues("liteapi.currency=EUR", "liteapi.guest-nationality=EE", "liteapi.search-limit=40",
                    "liteapi.base-url=https://api.liteapi.travel/v3.0", "liteapi.max-requests-per-second=4",
                    "liteapi.connect-timeout-ms=3000", "liteapi.read-timeout-ms=15000", "liteapi.upstream-timeout-seconds=8",
                    "liteapi.total-deadline-ms=20000", "liteapi.max-concurrent-requests=2", "liteapi.max-images=5");

    @Test
    void defaultsToMockWithoutAnyKey() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(AccommodationProvider.class)).isInstanceOf(MockAccommodationProvider.class);
        });
    }

    @Test
    void sandboxModeWithKeySelectsLiteApi() {
        runner.withPropertyValues("stay.provider.mode=liteapi-sandbox", "liteapi.sandbox-key=dummy").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(AccommodationProvider.class)).isInstanceOf(LiteApiAccommodationProvider.class);
            assertThat(ctx.getBean(AccommodationProvider.class).source()).isEqualTo(StaySource.LITEAPI_SANDBOX);
        });
    }

    @Test
    void sandboxModeWithoutKeyFailsStartupWithAClearMessage() {
        runner.withPropertyValues("stay.provider.mode=liteapi-sandbox", "liteapi.sandbox-key=").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("LITEAPI_SANDBOX_KEY");
        });
    }

    @Test
    void unknownProviderModeFailsStartup() {
        runner.withPropertyValues("stay.provider.mode=production").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void keyIsNeverSentToANonLoopbackHost() {
        runner.withPropertyValues("stay.provider.mode=liteapi-sandbox", "liteapi.sandbox-key=dummy",
                "liteapi.base-url=https://example.org/v3.0").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("loopback").doesNotContain("dummy");
        });
    }

    private static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null) r = r.getCause();
        return r.getMessage();
    }
}
