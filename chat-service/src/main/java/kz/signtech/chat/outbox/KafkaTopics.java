package kz.signtech.chat.outbox;

import kz.signtech.crm.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Чат-сервис — производитель событий чатов: топик его. Ключ — id диалога. */
@Configuration
class KafkaTopics {

    @Bean
    NewTopic chatEventsTopic() {
        return TopicBuilder.name(Topics.CHATS).partitions(3).replicas(1).build();
    }
}
