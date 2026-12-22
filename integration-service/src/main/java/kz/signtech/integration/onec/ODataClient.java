package kz.signtech.integration.onec;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import kz.signtech.integration.IntegrationProperties;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Стандартный OData-интерфейс 1С (standard.odata), Basic-авторизация.
 *
 * <p>Особенности, выясненные на живой базе:
 * <ul>
 *   <li>параметры подставляются прямо в URL, пробел — %20: на «+» из form-кодирования 1С отвечает 400;</li>
 *   <li>без $orderby страницы перекрываются, и одна позиция попадает в выгрузку несколько раз
 *       (ловили 1455 лишних строк из 2629) — сортировка обязательна, плюс дедуп по ключу;</li>
 *   <li>бухрегистр нельзя фильтровать по счёту (составное субконто → 500) — читаем весь и фильтруем у себя.</li>
 * </ul>
 */
public class ODataClient {

    private final RestClient http;
    private final String baseUrl;

    public ODataClient(IntegrationProperties.OneC config) {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(10));
        timeouts.setReadTimeout(Duration.ofSeconds(90));
        this.baseUrl = config.url().replaceAll("/+$", "");
        this.http = RestClient.builder()
                .requestFactory(timeouts)
                .defaultHeaders(h -> {
                    h.setBasicAuth(config.user() == null ? "" : config.user(),
                            config.password() == null ? "" : config.password(), StandardCharsets.UTF_8);
                    h.set("Accept", "application/json");
                })
                .build();
    }

    /** Одна страница. entity — уже с параметрами в скобках, например AccountingRegister_Типовой/Balance(...). */
    public List<JsonNode> page(String entity, String query) {
        URI uri = URI.create(baseUrl + "/" + encodePath(entity) + "?$format=json" + (query.isEmpty() ? "" : "&" + encodeQuery(query)));
        JsonNode body = http.get().uri(uri).retrieve().body(JsonNode.class);
        List<JsonNode> out = new ArrayList<>();
        if (body != null) {
            body.path("value").forEach(out::add);
        }
        return out;
    }

    /** Всё постранично, с обязательной сортировкой и дедупом по ключу записи. */
    public List<JsonNode> all(String entity, String query, String orderBy, int pageSize, int maxPages,
            Function<JsonNode, String> key) {
        List<JsonNode> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int skip = 0, n = 0; n < maxPages; n++, skip += pageSize) {
            String q = (query.isEmpty() ? "" : query + "&") + "$top=" + pageSize + "&$skip=" + skip
                    + (orderBy == null ? "" : "&$orderby=" + orderBy);
            List<JsonNode> chunk = page(entity, q);
            for (JsonNode r : chunk) {
                String k = key.apply(r);
                if (k == null || seen.add(k)) {
                    out.add(r);
                }
            }
            if (chunk.size() < pageSize) {
                break;
            }
        }
        return out;
    }

    /** Кириллица и скобки в пути: кодируем всё, кроме структурных символов OData. */
    static String encodePath(String path) {
        StringBuilder sb = new StringBuilder();
        for (char c : path.toCharArray()) {
            if (c < 128 && (Character.isLetterOrDigit(c) || "/_()=-.:'".indexOf(c) >= 0)) {
                sb.append(c);
            } else {
                sb.append(URLEncoder.encode(String.valueOf(c), StandardCharsets.UTF_8).replace("+", "%20"));
            }
        }
        return sb.toString();
    }

    static String encodeQuery(String query) {
        StringBuilder sb = new StringBuilder();
        for (char c : query.toCharArray()) {
            if (c < 128 && (Character.isLetterOrDigit(c) || "$&=,_-.'()/".indexOf(c) >= 0)) {
                sb.append(c);
            } else {
                sb.append(URLEncoder.encode(String.valueOf(c), StandardCharsets.UTF_8).replace("+", "%20"));
            }
        }
        return sb.toString();
    }
}
