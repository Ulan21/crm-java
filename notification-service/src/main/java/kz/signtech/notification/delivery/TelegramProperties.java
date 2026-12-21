package kz.signtech.notification.delivery;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Пустой bot-token — уведомления только пишутся в лог. */
@ConfigurationProperties("notification.telegram")
public record TelegramProperties(
        String botToken,
        String chatId,
        @DefaultValue("https://api.telegram.org") String baseUrl) {

    boolean enabled() {
        return botToken != null && !botToken.isBlank() && chatId != null && !chatId.isBlank();
    }
}
