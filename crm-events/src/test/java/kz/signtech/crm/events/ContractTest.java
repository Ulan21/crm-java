package kz.signtech.crm.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Контракт: формат JSON событий не должен меняться незаметно — от него зависят другие сервисы. */
class ContractTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void orderCreatedJsonShape() {
        var e = new OrderEvents.OrderCreated(1L, "ST-1000", 2L, "Алматы", new BigDecimal("52000.00"), "SITE", true);

        String text = json.writeValueAsString(e);

        assertThat(text).isEqualTo("""
                {"orderId":1,"number":"ST-1000","branchId":2,"branchName":"Алматы","total":52000.00,\
                "source":"SITE","fromIntegration":true}""");
    }

    @Test
    void consumerToleratesUnknownFields() {
        // производитель добавил поле — старый потребитель должен прочитать событие
        var e = JsonMapper.builder().disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build().readValue("""
                        {"leadId":5,"name":"Сауле","phone":"77012223344","newField":42}
                        """, LeadEvents.LeadCreated.class);

        assertThat(e.leadId()).isEqualTo(5L);
        assertThat(e.branchName()).isNull();
    }

    @Test
    void topicsByAggregate() {
        assertThat(Topics.forAggregate(OrderEvents.AGGREGATE)).isEqualTo(Topics.ORDERS);
        assertThat(Topics.forAggregate(LeadEvents.AGGREGATE)).isEqualTo(Topics.LEADS);
        assertThat(Topics.forAggregate(ChatEvents.AGGREGATE)).isEqualTo(Topics.CHATS);
    }

    @Test
    void chatUnansweredJsonShape() {
        var e = new ChatEvents.ChatUnanswered(7L, 1307L, "SignTech основной (ИИ)", "Асель", "77011234567", 5L,
                "Айдана", java.time.Instant.parse("2026-12-22T05:00:00Z"));

        assertThat(json.writeValueAsString(e)).isEqualTo("""
                {"chatId":7,"channelId":1307,"channelName":"SignTech основной (ИИ)","contactName":"Асель",\
                "phone":"77011234567","managerId":5,"managerName":"Айдана","waitingSince":"2026-12-22T05:00:00Z"}""");
    }
}
