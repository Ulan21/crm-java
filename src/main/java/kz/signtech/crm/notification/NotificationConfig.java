package kz.signtech.crm.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.web.client.RestClient;

@Configuration
@EnableResilientMethods
class NotificationConfig {

    @Bean
    @ConditionalOnMissingBean(Notifier.class)
    Notifier notifier(TelegramProperties props) {
        return props.enabled() ? new TelegramNotifier(RestClient.builder(), props) : new LogNotifier();
    }
}
