package com.stay.provider;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code STAY_PROVIDER=mock|liteapi-sandbox}. An unknown value fails startup at binding time. */
@ConfigurationProperties(prefix = "stay.provider")
public record StayProviderProperties(@DefaultValue("mock") ProviderMode mode) {
}
