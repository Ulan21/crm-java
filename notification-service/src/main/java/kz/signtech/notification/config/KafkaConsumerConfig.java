package kz.signtech.notification.config;

import java.time.Duration;
import kz.signtech.crm.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.core.JacksonException;

@Configuration
class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    /**
     * DLT создаём заранее с тем же числом партиций: recoverer кладёт сообщение в ту же партицию, что и исходное.
     * Если топика нет, первая отправка в DLT ждёт его автосоздания и подвешивает потребителя.
     */
    @Bean
    NewTopic orderEventsDlt() {
        return TopicBuilder.name(Topics.ORDERS + Topics.DLT_SUFFIX).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic leadEventsDlt() {
        return TopicBuilder.name(Topics.LEADS + Topics.DLT_SUFFIX).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic chatEventsDlt() {
        return TopicBuilder.name(Topics.CHATS + Topics.DLT_SUFFIX).partitions(3).replicas(1).build();
    }

    /**
     * Ошибка обработки: повторяем с растущей паузой, затем — в DLT, чтобы одно «ядовитое» сообщение
     * не блокировало партицию. Битый JSON и 4xx от Telegram повторять бессмысленно — сразу в DLT.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template,
            @Value("${notification.kafka.retry.initial-interval}") Duration initial,
            @Value("${notification.kafka.retry.max-elapsed}") Duration maxElapsed) {
        var recoverer = new DeadLetterPublishingRecoverer(template);
        var backOff = new ExponentialBackOff(initial.toMillis(), 2.0);
        backOff.setMaxElapsedTime(maxElapsed.toMillis());
        var handler = new DefaultErrorHandler((record, ex) -> {
            log.error("Сообщение {}-{}@{} отправлено в DLT: {}", record.topic(), record.partition(), record.offset(),
                    ex.getMessage());
            recoverer.accept(record, ex);
        }, backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class,
                HttpClientErrorException.class);
        return handler;
    }
}
