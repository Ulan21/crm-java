package kz.signtech.crm.common.config;

import java.time.Duration;
import kz.signtech.crm.outbox.Topics;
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
import tools.jackson.core.JacksonException;

@Configuration
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    /** 3 партиции: события одного заказа идут по порядку (ключ = id), разные заказы — параллельно. */
    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(Topics.ORDERS).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic leadEventsTopic() {
        return TopicBuilder.name(Topics.LEADS).partitions(3).replicas(1).build();
    }

    /**
     * DLT создаём заранее с тем же числом партиций: recoverer кладёт сообщение в ту же партицию, что и исходное.
     * Если топика нет, первая отправка в DLT ждёт его автосоздания и подвешивает потребителя.
     */
    @Bean
    NewTopic orderEventsDlt() {
        return TopicBuilder.name(Topics.ORDERS + "-dlt").partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic leadEventsDlt() {
        return TopicBuilder.name(Topics.LEADS + "-dlt").partitions(3).replicas(1).build();
    }

    /**
     * Ошибка в потребителе: повторяем с растущей паузой, потом перекладываем сообщение в DLT
     * (топик с суффиксом -dlt), чтобы одно «ядовитое» сообщение не блокировало партицию.
     * Битый JSON повторять бессмысленно — сразу в DLT.
     */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template,
            @Value("${crm.kafka.retry.initial-interval:1s}") Duration initial,
            @Value("${crm.kafka.retry.max-elapsed:30s}") Duration maxElapsed) {
        var recoverer = new DeadLetterPublishingRecoverer(template);
        var backOff = new ExponentialBackOff(initial.toMillis(), 2.0);
        backOff.setMaxElapsedTime(maxElapsed.toMillis());
        var handler = new DefaultErrorHandler((record, ex) -> {
            log.error("Сообщение {}-{}@{} отправлено в DLT: {}", record.topic(), record.partition(), record.offset(),
                    ex.getMessage());
            recoverer.accept(record, ex);
        }, backOff);
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class);
        return handler;
    }
}
