package kz.signtech.notification.delivery;

import java.time.Duration;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Отправка в Telegram Bot API. Сетевые сбои и 5xx повторяются с растущей паузой (@Retryable из Spring 7);
 * 4xx (неверный chat_id, бот заблокирован) повторять бессмысленно — сообщение уйдёт в DLT.
 */
class TelegramNotifier implements Notifier {

    private final RestClient http;
    private final TelegramProperties props;

    TelegramNotifier(TelegramProperties props) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(3));
        timeouts.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder().baseUrl(props.baseUrl()).requestFactory(timeouts).build();
        this.props = props;
    }

    @Override
    public String channel() {
        return "TELEGRAM";
    }

    @Override
    @Retryable(includes = {ResourceAccessException.class, HttpServerErrorException.class},
            maxRetries = 3, delay = 200, multiplier = 2)
    public void send(String text) {
        http.post()
                .uri("/bot{token}/sendMessage", props.botToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("chat_id", props.chatId(), "text", text, "disable_web_page_preview", true))
                .retrieve()
                .toBodilessEntity();
    }
}
