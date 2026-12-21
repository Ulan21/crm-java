package kz.signtech.crm.common.config;

import kz.signtech.crm.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * CRM — производитель событий: владеет своими топиками. DLT-топики создаёт потребитель
 * (notification-service), потому что это его способ обработки ошибок.
 */
@Configuration
public class KafkaConfig {

    /** 3 партиции: события одного заказа идут по порядку (ключ = id), разные заказы — параллельно. */
    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(Topics.ORDERS).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic leadEventsTopic() {
        return TopicBuilder.name(Topics.LEADS).partitions(3).replicas(1).build();
    }
}
