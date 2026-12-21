package kz.signtech.crm.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/** @Async и @Scheduled выполняются на виртуальных потоках (spring.threads.virtual.enabled=true). */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {
}
