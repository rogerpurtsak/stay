package com.stay.provider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.liteapi.LiteApiAccommodationProvider;
import com.stay.provider.liteapi.LiteApiProperties;
import com.stay.provider.mock.MockAccommodationProvider;
import com.stay.stays.StayRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({StayProviderProperties.class, LiteApiProperties.class})
public class ProviderConfig {

    private static final Logger log = LoggerFactory.getLogger(ProviderConfig.class);

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public AccommodationProvider accommodationProvider(StayProviderProperties providerProps,
                                                       LiteApiProperties liteApi,
                                                       StayRepository stayRepository,
                                                       ObjectMapper objectMapper,
                                                       Clock clock) {
        log.info("event=provider_selected mode={}", providerProps.mode());
        return switch (providerProps.mode()) {
            case MOCK -> new MockAccommodationProvider(stayRepository, clock);
            case LITEAPI_SANDBOX -> {
                liteApi.validateForSandbox();   // fails startup with a clear message, never logs the key
                yield LiteApiAccommodationProvider.create(liteApi, objectMapper, clock);
            }
        };
    }
}
