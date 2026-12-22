package com.housingplatform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(
        exclude = {RedisAutoConfiguration.class, RedisRepositoriesAutoConfiguration.class
            // Redis is conditionally enabled via RedisConfig only when rate limiting is
            // enabled
        })
@EnableJpaAuditing
@EnableAsync
@EnableCaching
public class HousingPlatformApplication {

    static {
        // Every stored moment is UTC (shared.util.PlatformTime). Said here, not left to the machine
        // the server happens to run on.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
    }

    public static void main(String[] args) {
        SpringApplication.run(HousingPlatformApplication.class, args);
    }
}
