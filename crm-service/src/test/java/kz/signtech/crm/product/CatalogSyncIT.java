package kz.signtech.crm.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Каталог и остатки из 1С: снимок целиком, внутренний API под X-Internal-Token. */
class CatalogSyncIT extends IntegrationTest {

    static final String ACRYL = "0b3a1c5e-1111-11ee-948e-000c2901b98a";
    static final String NEON = "0b3a1c5e-2222-11ee-948e-000c2901b98a";
    static final String OLD = "0b3a1c5e-3333-11ee-948e-000c2901b98a";

    @Test
    void needsInternalToken() throws Exception {
        mvc.perform(put("/internal/catalog/products").contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void snapshotCreatesUpdatesAndDeactivates() throws Exception {
        snapshot("""
                {"items":[
                  {"externalId":"%s","sku":"JM8617","name":"Акрил 3мм Зеленый JM8617 (1.25*2.45м)","group":"Листовой акрил","price":22000},
                  {"externalId":"%s","sku":"","name":"Гибкий неон 12V","group":"Неон","price":4300},
                  {"externalId":"%s","sku":"JM8617","name":"Снятый товар","group":"Листовой акрил","price":100}]}"""
                .formatted(ACRYL, NEON, OLD))
                .andExpect(jsonPath("$.created").value(3));

        // пустой и повторяющийся артикул заменён началом GUID
        assertThat(skuOf(NEON)).isEqualTo("1C-0b3a1c5e");
        assertThat(skuOf(OLD)).isEqualTo("1C-0b3a1c5e-3333");   // то же начало GUID — артикул длиннее

        snapshot("""
                {"items":[
                  {"externalId":"%s","sku":"JM8617","name":"Акрил 3мм Зеленый JM8617 (1.25*2.45м)","group":"Листовой акрил","price":23500},
                  {"externalId":"%s","sku":"","name":"Гибкий неон 12V","group":"Неон","price":4300}]}"""
                .formatted(ACRYL, NEON))
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.updated").value(1))
                .andExpect(jsonPath("$.unchanged").value(1))
                .andExpect(jsonPath("$.deactivated").value(1));

        assertThat(jdbc.queryForObject("SELECT price FROM products WHERE external_id = ?", BigDecimal.class, ACRYL))
                .isEqualByComparingTo("23500");
        assertThat(jdbc.queryForObject("SELECT active FROM products WHERE external_id = ?", Boolean.class, OLD)).isFalse();
    }

    @Test
    void stockSnapshotSetsMissingToZero() throws Exception {
        snapshot("""
                {"items":[{"externalId":"%s","name":"Акрил","price":22000},{"externalId":"%s","name":"Неон","price":4300}]}"""
                .formatted(ACRYL, NEON));

        internal("/internal/catalog/stock", """
                {"at":"2026-12-22T06:00:00Z","quantities":{"%s":12.5}}""".formatted(ACRYL))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT stock_qty FROM products WHERE external_id = ?", BigDecimal.class, ACRYL))
                .isEqualByComparingTo("12.5");
        assertThat(jdbc.queryForObject("SELECT stock_qty FROM products WHERE external_id = ?", BigDecimal.class, NEON))
                .isEqualByComparingTo("0");
    }

    @Test
    void excludedProductIsTakenOffSaleAndBack() throws Exception {
        snapshot("""
                {"items":[{"externalId":"%s","name":"Акрил","price":22000}]}""".formatted(ACRYL));

        internal("/internal/catalog/excluded", "{\"externalIds\":[\"%s\"],\"excluded\":true}".formatted(ACRYL))
                .andExpect(jsonPath("$.changed").value(1));
        assertThat(jdbc.queryForObject("SELECT active FROM products WHERE external_id = ?", Boolean.class, ACRYL)).isFalse();

        internal("/internal/catalog/excluded", "{\"externalIds\":[\"%s\"],\"excluded\":false}".formatted(ACRYL));
        assertThat(jdbc.queryForObject("SELECT active FROM products WHERE external_id = ?", Boolean.class, ACRYL)).isTrue();
    }

    private String skuOf(String guid) {
        return jdbc.queryForObject("SELECT sku FROM products WHERE external_id = ?", String.class, guid);
    }

    private ResultActions snapshot(String json) throws Exception {
        return internal("/internal/catalog/products", json).andExpect(status().isOk());
    }

    private ResultActions internal(String path, String json) throws Exception {
        return mvc.perform(put(path).header("X-Internal-Token", "dev-internal-token")
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)));
    }
}
