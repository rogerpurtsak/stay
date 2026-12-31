package com.stay.common;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs (trip purge). Tests can turn them off with {@code stay.scheduling.enabled=false}. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "stay.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
