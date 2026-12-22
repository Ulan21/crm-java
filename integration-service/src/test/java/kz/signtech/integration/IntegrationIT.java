package kz.signtech.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

/**
 * Сервис обмена целиком: своя база — настоящий PostgreSQL; 1С и CRM — WireMock с ответами в формате
 * живых систем; база сайта — штатные таблицы Битрикса в H2 (режим MySQL).
 */
@SpringBootTest(properties = {
    "integration.onec.user=odata.user",
    "integration.onec.password=secret",
    "integration.bitrix.enabled=true",
    "integration.bitrix.url=" + IntegrationIT.BITRIX_URL,
    "integration.bitrix.user=sa",
    "integration.bitrix.password=",
    "integration.bitrix.form-ids=4,7"
})
@AutoConfigureMockMvc
@EnableWireMock({
    @ConfigureWireMock(name = "onec", baseUrlProperties = "integration.onec.url"),
    @ConfigureWireMock(name = "crm", baseUrlProperties = "integration.crm.base-url")
})
class IntegrationIT {

    static final String BITRIX_URL = "jdbc:h2:mem:bitrix;MODE=MySQL;DATABASE_TO_LOWER=FALSE;DB_CLOSE_DELAY=-1;NON_KEYWORDS=VALUE,SYSTEM";
    static final String SECRET = "dev-only-secret-change-me-0123456789abcdef";
    static final String RETAIL = "d017b64f-6b41-11e5-82bc-acb57df7ceec";
    static final String WHOLESALE = "aaaaaaaa-6b41-11e5-82bc-acb57df7ceec";
    static final String ACC_1330 = "35607e12-6190-11eb-948e-000c2901b98a";
    static final String BRATSKAYA = "0fa367e1-6935-11e5-82ba-acb57df7ceec";
    static final String PROMBAZA = "9f6817c0-e428-11e9-812c-005056011c44";
    static final String ACRYL = "35a1c0de-0000-11ee-948e-000c2901b98a";
    static final String NEON = "35a1c0de-1111-11ee-948e-000c2901b98a";

    private static PostgreSQLContainer postgres;
    private static Connection bitrixKeepAlive;

    @InjectWireMock("onec")
    WireMockServer onec;

    @InjectWireMock("crm")
    WireMockServer crm;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static synchronized void infrastructure(DynamicPropertyRegistry registry) {
        var env = System.getenv();
        if (env.containsKey("TEST_INTEGRATION_DB_URL")) {
            registry.add("spring.datasource.url", () -> env.get("TEST_INTEGRATION_DB_URL"));
            registry.add("spring.datasource.username", () -> env.getOrDefault("TEST_DB_USER", "crm"));
            registry.add("spring.datasource.password", () -> env.getOrDefault("TEST_DB_PASSWORD", "crm"));
        } else {
            if (postgres == null) {
                postgres = new PostgreSQLContainer("postgres:18-alpine");
                postgres.start();
            }
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    @BeforeAll
    static void bitrixSchema() throws Exception {
        if (bitrixKeepAlive == null) {
            bitrixKeepAlive = DriverManager.getConnection(BITRIX_URL + ";INIT=RUNSCRIPT FROM 'classpath:bitrix-schema.sql'", "sa", "");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE sync_runs, catalog_excluded");
        jdbc.update("UPDATE site_cursor SET last_id = 0");
        try (var st = bitrixKeepAlive.createStatement()) {
            for (String t : List.of("b_sale_order", "b_sale_order_props_value", "b_user", "b_sale_order_payment",
                    "b_sale_order_delivery", "b_sale_basket", "b_form_result", "b_form_result_answer")) {
                st.execute("DELETE FROM " + t);
            }
        }
        crm.resetAll();
        onec.resetAll();
        crm.stubFor(put("/internal/catalog/products")
                .willReturn(okJson("{\"created\":2,\"updated\":0,\"deactivated\":0,\"unchanged\":0}")));
        crm.stubFor(put("/internal/catalog/stock").willReturn(okJson("{\"products\":2}")));
        crm.stubFor(put("/internal/catalog/excluded").willReturn(okJson("{\"changed\":1}")));
        crm.stubFor(post("/api/integration/site/orders").willReturn(okJson("{\"id\":1,\"created\":true}")));
        crm.stubFor(post("/api/integration/site/leads").willReturn(okJson("{\"id\":1,\"created\":true}")));
    }

    // ---------- 1С ----------

    @Test
    void catalogTakesLatestRetailPriceAndTopGroup() throws Exception {
        // номенклатура: папки, позиции, удалённая, без цены; вторая страница повторяет позицию с первой
        onec.stubFor(get(urlPathMatching("/Catalog_.*")).withQueryParam("$skip", equalTo("0")).willReturn(okJson("""
                {"value":[
                  {"Ref_Key":"f-root","Description":"Листовые материалы","Parent_Key":"00000000-0000-0000-0000-000000000000","IsFolder":true},
                  {"Ref_Key":"f-acr","Description":"Акрил","Parent_Key":"f-root","IsFolder":true},
                  {"Ref_Key":"%s","Description":"Акрил 3мм Зеленый JM8617 (1.25*2.45м) ","Parent_Key":"f-acr","IsFolder":false,"Артикул":"JM8617"},
                  {"Ref_Key":"%s","Description":"Гибкий неон 12V","Parent_Key":"f-root","IsFolder":false,"Артикул":""},
                  {"Ref_Key":"deleted","Description":"Старый товар","Parent_Key":"f-acr","IsFolder":false,"DeletionMark":true},
                  {"Ref_Key":"no-price","Description":"Без цены","Parent_Key":"f-acr","IsFolder":false}
                ]}""".formatted(ACRYL, NEON)).withHeader("Content-Type", "application/json; charset=utf-8")));
        onec.stubFor(get(urlPathMatching("/InformationRegister_.*")).willReturn(okJson("""
                {"value":[
                  {"Recorder":"doc1","RecordSet":[
                    {"Period":"2026-10-01T00:00:00","Номенклатура_Key":"%1$s","ТипЦен_Key":"%3$s","Цена":21000,"Active":true},
                    {"Period":"2026-10-01T00:00:00","Номенклатура_Key":"%2$s","ТипЦен_Key":"%3$s","Цена":4300,"Active":true}]},
                  {"Recorder":"doc2","RecordSet":[
                    {"Period":"2026-12-01T00:00:00","Номенклатура_Key":"%1$s","ТипЦен_Key":"%3$s","Цена":22000,"Active":true},
                    {"Period":"2026-12-05T00:00:00","Номенклатура_Key":"%1$s","ТипЦен_Key":"%4$s","Цена":18000,"Active":true}]}
                ]}""".formatted(ACRYL, NEON, RETAIL, WHOLESALE))));

        admin(MockMvcRequestBuilders.post("/api/exchange/1c/catalog/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from1c").value(2))
                .andExpect(jsonPath("$.created").value(2));

        LoggedRequest sent = crm.findAll(putRequestedFor(urlEqualTo("/internal/catalog/products"))).getFirst();
        String body = sent.getBodyAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.items[*].externalId")).containsExactlyInAnyOrder(ACRYL, NEON);
        // последняя розничная (22 000), а не оптовая и не старая
        assertThat(JsonPath.<List<Number>>read(body, "$.items[?(@.externalId == '" + ACRYL + "')].price"))
                .containsExactly(22000);
        assertThat(JsonPath.<List<String>>read(body, "$.items[?(@.externalId == '" + ACRYL + "')].group"))
                .containsExactly("Листовые материалы");
        assertThat(JsonPath.<List<String>>read(body, "$.items[?(@.externalId == '" + ACRYL + "')].name"))
                .containsExactly("Акрил 3мм Зеленый JM8617 (1.25*2.45м)");
        // страницы с сортировкой (без неё 1С отдаёт перекрывающиеся страницы) и Basic-авторизация
        onec.verify(getRequestedFor(urlPathMatching("/Catalog_.*")).withQueryParam("$orderby", equalTo("Ref_Key"))
                .withHeader("Authorization", equalTo("Basic b2RhdGEudXNlcjpzZWNyZXQ=")));
        assertThat(lastRun()).containsEntry("kind", "ONEC_CATALOG").containsEntry("status", "OK");
    }

    /** «Убрать из каталога»: сразу в CRM, и при следующем обмене позиция в снимок не попадает. */
    @Test
    void excludedItemStaysOutOfCatalog() throws Exception {
        String head = jwt(List.of("SECTION_PRODUCTS", "ROLE_HEAD"));
        mvc.perform(MockMvcRequestBuilders.post("/api/exchange/1c/exclude").header("Authorization", "Bearer " + head)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"guids\":[\"" + NEON.toUpperCase() + "\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(1));
        crm.verify(putRequestedFor(urlEqualTo("/internal/catalog/excluded"))
                .withRequestBody(matchingJsonPath("$.externalIds[0]", equalTo(NEON)))
                .withRequestBody(matchingJsonPath("$.excluded", equalTo("true"))));

        onec.stubFor(get(urlPathMatching("/Catalog_.*")).willReturn(okJson("""
                {"value":[{"Ref_Key":"%s","Description":"Акрил","IsFolder":false},{"Ref_Key":"%s","Description":"Неон","IsFolder":false}]}"""
                .formatted(ACRYL, NEON))));
        onec.stubFor(get(urlPathMatching("/InformationRegister_.*")).willReturn(okJson("""
                {"value":[{"Recorder":"d","RecordSet":[
                  {"Period":"2026-12-01T00:00:00","Номенклатура_Key":"%s","ТипЦен_Key":"%s","Цена":1},
                  {"Period":"2026-12-01T00:00:00","Номенклатура_Key":"%s","ТипЦен_Key":"%s","Цена":2}]}]}"""
                .formatted(ACRYL, RETAIL, NEON, RETAIL))));

        admin(MockMvcRequestBuilders.post("/api/exchange/1c/catalog/sync"))
                .andExpect(jsonPath("$.from1c").value(2)).andExpect(jsonPath("$.excluded").value(1));
        String body = crm.findAll(putRequestedFor(urlEqualTo("/internal/catalog/products"))).getFirst().getBodyAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.items[*].externalId")).containsExactly(ACRYL);
    }

    @Test
    void stockSumsAlmatyWarehousesOfAccount1330() throws Exception {
        onec.stubFor(get(urlPathMatching("/AccountingRegister_.*")).willReturn(okJson("""
                {"value":[
                  {"Account_Key":"%1$s","ExtDimension1":"%2$s","ExtDimension1_Type":"StandardODATA.Catalog_Номенклатура","ExtDimension3":"%3$s","КоличествоBalance":10},
                  {"Account_Key":"%1$s","ExtDimension1":"%2$s","ExtDimension1_Type":"StandardODATA.Catalog_Номенклатура","ExtDimension3":"%4$s","КоличествоBalance":2.5},
                  {"Account_Key":"%1$s","ExtDimension1":"%2$s","ExtDimension1_Type":"StandardODATA.Catalog_Номенклатура","ExtDimension3":"astana-wh","КоличествоBalance":100},
                  {"Account_Key":"other-account","ExtDimension1":"%5$s","ExtDimension1_Type":"StandardODATA.Catalog_Номенклатура","ExtDimension3":"%3$s","КоличествоBalance":7},
                  {"Account_Key":"%1$s","ExtDimension1":"contractor","ExtDimension1_Type":"StandardODATA.Catalog_Контрагенты","ExtDimension3":"%3$s","КоличествоBalance":1}
                ]}""".formatted(ACC_1330, ACRYL, BRATSKAYA, PROMBAZA, NEON))));

        admin(MockMvcRequestBuilders.post("/api/exchange/1c/stock/sync"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inStock").value(1));

        String body = crm.findAll(putRequestedFor(urlEqualTo("/internal/catalog/stock"))).getFirst().getBodyAsString();
        assertThat(((Number) JsonPath.read(body, "$.quantities['" + ACRYL + "']")).doubleValue()).isEqualTo(12.5);
        assertThat(body).doesNotContain(NEON);
    }

    @Test
    void oneCFailureIsLoggedAndReportedAs502() throws Exception {
        onec.stubFor(get(urlPathMatching("/AccountingRegister_.*")).willReturn(aResponse().withStatus(500)));

        admin(MockMvcRequestBuilders.post("/api/exchange/1c/stock/sync")).andExpect(status().isBadGateway());

        assertThat(lastRun()).containsEntry("status", "FAILED");
        crm.verify(0, putRequestedFor(urlEqualTo("/internal/catalog/stock")));
    }

    @Test
    void onlyAdminRunsExchangeButSalesSeeTheLog() throws Exception {
        String manager = jwt(List.of("SECTION_PRODUCTS", "ROLE_MANAGER"));
        mvc.perform(MockMvcRequestBuilders.post("/api/exchange/1c/stock/sync").header("Authorization", "Bearer " + manager))
                .andExpect(status().isForbidden());
        mvc.perform(MockMvcRequestBuilders.get("/api/exchange/runs").header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk());
        mvc.perform(MockMvcRequestBuilders.get("/api/exchange/runs")).andExpect(status().isUnauthorized());
    }

    // ---------- сайт ----------

    @Test
    void siteWebhookPullsOrderFromBitrix() throws Exception {
        bitrix("""
                INSERT INTO b_user VALUES (55, 'Асель', 'Нурланова', 'asel@example.com', '', '+77011234567', 'Алматы');
                INSERT INTO b_sale_order VALUES (1201, 'as', '1201', 44000, 'KZT', 'N', 'N', 'N', 55, 'Позвоните до обеда', '', '');
                INSERT INTO b_sale_order_props_value (ORDER_ID, CODE, VALUE) VALUES (1201, 'FIO', ''), (1201, 'ADDRESS', 'Алматы, ул. Братская 33/1');
                INSERT INTO b_sale_order_payment (ORDER_ID, PAY_SYSTEM_ID) VALUES (1201, 1);
                INSERT INTO b_sale_order_delivery (ORDER_ID, DELIVERY_ID, SYSTEM) VALUES (1201, 1, 'Y'), (1201, 3, 'N');
                INSERT INTO b_sale_basket (ORDER_ID, PRODUCT_ID, NAME, PRICE, QUANTITY) VALUES
                  (1201, 82807, 'Акрил 3мм Зеленый JM8617', 22000, 2);""");

        mvc.perform(MockMvcRequestBuilders.post("/api/exchange/bitrix/order").header("X-Webhook-Secret", "dev-webhook-secret")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":1201}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("CREATED"));

        crm.verify(postRequestedFor(urlEqualTo("/api/integration/site/orders"))
                .withHeader("X-Webhook-Secret", equalTo("dev-webhook-secret"))
                .withRequestBody(matchingJsonPath("$.externalId", equalTo("bitrix-1201")))
                .withRequestBody(matchingJsonPath("$.branchCode", equalTo("ALA")))
                .withRequestBody(matchingJsonPath("$.customerName", equalTo("Асель Нурланова")))
                .withRequestBody(matchingJsonPath("$.phone", equalTo("+77011234567")))
                .withRequestBody(matchingJsonPath("$.deliveryType", equalTo("PICKUP")))
                .withRequestBody(matchingJsonPath("$.items[0].externalId", equalTo(ACRYL)))
                .withRequestBody(matchingJsonPath("$.comment", com.github.tomakehurst.wiremock.client.WireMock
                        .containing("Оплата: Банковский перевод (Компании)"))));
    }

    @Test
    void webhookNeedsSecret() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/exchange/bitrix/order").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":1}")).andExpect(status().isUnauthorized());
    }

    @Test
    void reconcileTakesOnlyNewOrdersOfOurSitesAndForms() throws Exception {
        bitrix("""
                INSERT INTO b_sale_order VALUES (1301, 'as', '1301', 4300, 'KZT', 'Y', 'N', 'P', NULL, '', '', '');
                INSERT INTO b_sale_order_props_value (ORDER_ID, CODE, VALUE) VALUES (1301, 'FIO', 'Тимур'), (1301, 'PHONE', '87019998877');
                INSERT INTO b_sale_basket (ORDER_ID, PRODUCT_ID, NAME, PRICE, QUANTITY) VALUES (1301, 82808, 'Гибкий неон 12V', 4300, 1);
                INSERT INTO b_sale_order VALUES (1302, 's1', '1302', 100, 'KZT', 'N', 'N', 'N', NULL, '', '', '');
                INSERT INTO b_sale_order VALUES (1303, 'as', '1303', 100, 'KZT', 'N', 'N', 'N', NULL, '', '', '');
                INSERT INTO b_sale_basket (ORDER_ID, PRODUCT_ID, NAME, PRICE, QUANTITY) VALUES (1303, 82807, 'Акрил', 100, 1);
                INSERT INTO b_form_result VALUES (501, 4), (502, 16);
                INSERT INTO b_form_result_answer (RESULT_ID, FIELD_ID, USER_TEXT) VALUES
                  (501, 1, 'Мадина'), (501, 2, '+7 702 111 22 33'), (501, 3, 'Фрезерный станок 1325');""");
        // заказ 1303 без телефона: CRM его не примет, но сверка не должна на нём застрять
        crm.stubFor(post("/api/integration/site/orders")
                .withRequestBody(matchingJsonPath("$.externalId", equalTo("bitrix-1303")))
                .willReturn(aResponse().withStatus(400).withBody("{\"code\":\"validation_failed\"}")));

        admin(MockMvcRequestBuilders.post("/api/exchange/site/reconcile"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders.CREATED").value(1))
                .andExpect(jsonPath("$.orders.REJECTED").value(1))
                .andExpect(jsonPath("$.leads.CREATED").value(1));

        crm.verify(postRequestedFor(urlEqualTo("/api/integration/site/leads"))
                .withRequestBody(matchingJsonPath("$.externalId", equalTo("form-501")))
                .withRequestBody(matchingJsonPath("$.formName", equalTo("Заказать звонок")))
                .withRequestBody(matchingJsonPath("$.productName", equalTo("Фрезерный станок 1325"))));
        assertThat(jdbc.queryForObject("SELECT last_id FROM site_cursor WHERE kind = 'ORDER'", Long.class)).isEqualTo(1303);

        // повторная сверка: новых нет — в CRM ничего не уходит
        crm.resetRequests();
        admin(MockMvcRequestBuilders.post("/api/exchange/site/reconcile")).andExpect(status().isOk());
        crm.verify(0, postRequestedFor(urlPathMatching("/api/integration/site/.*")));
    }

    // ---------- helpers ----------

    private void bitrix(String sql) throws Exception {
        try (var st = bitrixKeepAlive.createStatement()) {
            for (String s : sql.split(";")) {
                if (!s.isBlank()) {
                    st.execute(s);
                }
            }
        }
    }

    private Map<String, Object> lastRun() {
        return jdbc.queryForMap("SELECT kind, status FROM sync_runs ORDER BY id DESC LIMIT 1");
    }

    private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + jwt(List.of("SECTION_PRODUCTS", "ROLE_ADMIN"))));
    }

    private static String jwt(List<String> authorities) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        var claims = JwtClaimsSet.builder().issuer("crm").subject("1").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300)).claim("authorities", authorities).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
