package kz.signtech.crm.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** @Async выполняется на виртуальных потоках (spring.threads.virtual.enabled=true). */
@Configuration
@EnableAsync
public class AsyncConfig {
}
