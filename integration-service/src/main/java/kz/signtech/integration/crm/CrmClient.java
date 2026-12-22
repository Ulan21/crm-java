package kz.signtech.integration.crm;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import kz.signtech.integration.IntegrationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Куда сервис обмена отдаёт данные. Каталог и остатки — во внутренний API CRM (X-Internal-Token);
 * заказы и заявки сайта — в те же вебхуки, что принимают их от сайта (X-Webhook-Secret):
 * у CRM одна точка входа для заказа с сайта и одна идемпотентность по externalId.
 */
@Component
public class CrmClient {

    private final RestClient http;
    private final IntegrationProperties props;

    public CrmClient(IntegrationProperties props) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(3));
        // снимок каталога — несколько тысяч позиций в одной транзакции CRM
        timeouts.setReadTimeout(Duration.ofSeconds(120));
        this.http = RestClient.builder().baseUrl(props.crm().baseUrl()).requestFactory(timeouts).build();
        this.props = props;
    }

    public record CatalogItem(String externalId, String sku, String name, String group, BigDecimal price) {
    }

    public JsonNode putCatalog(List<CatalogItem> items) {
        return http.put().uri("/internal/catalog/products").header("X-Internal-Token", props.crm().internalToken())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("items", items)).retrieve().body(JsonNode.class);
    }

    public JsonNode putStock(Map<String, BigDecimal> quantities, Instant at) {
        return http.put().uri("/internal/catalog/stock").header("X-Internal-Token", props.crm().internalToken())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("at", at, "quantities", quantities))
                .retrieve().body(JsonNode.class);
    }

    public void putExcluded(List<String> guids, boolean excluded) {
        http.put().uri("/internal/catalog/excluded").header("X-Internal-Token", props.crm().internalToken())
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("externalIds", guids, "excluded", excluded))
                .retrieve().toBodilessEntity();
    }

    /** @return ответ CRM: {id, created} — created=false, если заказ уже был (повтор). */
    public JsonNode postSiteOrder(Map<String, Object> order) {
        return http.post().uri("/api/integration/site/orders").header("X-Webhook-Secret", props.webhookSecret())
                .contentType(MediaType.APPLICATION_JSON).body(order).retrieve().body(JsonNode.class);
    }

    public JsonNode postSiteLead(Map<String, Object> lead) {
        return http.post().uri("/api/integration/site/leads").header("X-Webhook-Secret", props.webhookSecret())
                .contentType(MediaType.APPLICATION_JSON).body(lead).retrieve().body(JsonNode.class);
    }
}
