package kz.signtech.notification.delivery;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

@Configuration
@EnableResilientMethods
class DeliveryConfig {

    @Bean
    Notifier notifier(TelegramProperties props) {
        return props.enabled() ? new TelegramNotifier(props) : new LogNotifier();
    }
}
