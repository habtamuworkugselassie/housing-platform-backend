package com.housingplatform.purchase.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on every {@code @Scheduled} job in the application. On by default; set {@code
 * app.scheduling.enabled=false} (env {@code APP_SCHEDULING_ENABLED}) to start a second copy of the
 * backend, such as a local debug session against production data, without it sending reminders or
 * expiring orders alongside the live server.
 */
@Configuration
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
@EnableScheduling
public class PurchaseSchedulingConfig {}
