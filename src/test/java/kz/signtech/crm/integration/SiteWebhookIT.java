package kz.signtech.crm.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class SiteWebhookIT extends IntegrationTest {

    private static final String ORDER = """
            {"externalId":"site-555","customerName":"Гульнара","phone":"87015556677","branchCode":"AST",
             "items":[{"sku":"LED-P10","name":"LED P10","price":12000,"quantity":2}]}
            """;

    @Test
    void rejectsWrongSecret() throws Exception {
        call(post("/api/integration/site/orders"), null, ORDER).andExpect(status().isUnauthorized());
        call(post("/api/integration/site/orders").header("X-Webhook-Secret", "wrong"), null, ORDER)
                .andExpect(status().isUnauthorized());
        // и JWT сюда не пускает
        call(post("/api/integration/site/orders"), adminToken(), ORDER).andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedWebhookIsIdempotent() throws Exception {
        webhook().andExpect(status().isCreated()).andExpect(jsonPath("$.created").value(true));
        webhook().andExpect(status().isOk()).andExpect(jsonPath("$.created").value(false));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT b.code FROM orders o JOIN branches b ON b.id = o.branch_id",
                String.class)).isEqualTo("AST");
    }

    @Test
    void simultaneousDuplicatesCreateOneOrder() throws Exception {
        int parallel = 5;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> codes = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(parallel)) {
            for (int i = 0; i < parallel; i++) {
                codes.add(pool.submit(() -> {
                    start.await();
                    return webhook().andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : codes) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsOnly(200, 201).containsOnlyOnce(201);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Long.class)).isEqualTo(1);
    }

    @Test
    void knownSkuIsLinkedToCatalog() throws Exception {
        call(post("/api/products"), adminToken(), """
                {"sku":"led-p10","name":"LED-модуль P10","price":12500}
                """).andExpect(status().isCreated());

        webhook().andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_items WHERE product_id IS NOT NULL", Long.class))
                .isEqualTo(1);
        // цена — та, что пришла с сайта, а не из каталога
        assertThat(jdbc.queryForObject("SELECT total FROM orders", java.math.BigDecimal.class))
                .isEqualByComparingTo("24000");
    }

    private org.springframework.test.web.servlet.ResultActions webhook() throws Exception {
        return call(post("/api/integration/site/orders").header("X-Webhook-Secret", WEBHOOK_SECRET), null, ORDER);
    }
}
