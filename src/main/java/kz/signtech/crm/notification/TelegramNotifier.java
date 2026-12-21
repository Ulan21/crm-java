package kz.signtech.crm.notification;

import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Отправка в Telegram Bot API. Сетевые сбои и 5xx повторяются с растущей паузой (@Retryable из Spring 7);
 * 4xx (неверный chat_id, бот заблокирован) повторять бессмысленно — ошибка уходит выше, и сообщение
 * в итоге попадёт в DLT.
 */
public class TelegramNotifier implements Notifier {

    private static final Logger log = LoggerFactory.getLogger(TelegramNotifier.class);

    private final RestClient http;
    private final TelegramProperties props;

    TelegramNotifier(RestClient.Builder builder, TelegramProperties props) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(3));
        timeouts.setReadTimeout(Duration.ofSeconds(5));
        this.http = builder.baseUrl(props.baseUrl()).requestFactory(timeouts).build();
        this.props = props;
    }

    @Override
    @Retryable(includes = {ResourceAccessException.class, HttpServerErrorException.class},
            maxRetries = 3, delay = 500, multiplier = 2)
    public void send(String text) {
        http.post()
                .uri("/bot{token}/sendMessage", props.botToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("chat_id", props.chatId(), "text", text, "disable_web_page_preview", true))
                .retrieve()
                .toBodilessEntity();
        log.debug("Telegram: отправлено «{}»", text);
    }
}
