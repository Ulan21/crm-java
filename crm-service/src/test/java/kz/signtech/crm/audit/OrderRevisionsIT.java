package kz.signtech.crm.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class OrderRevisionsIT extends IntegrationTest {

    @Test
    void everyChangeIsAVersionWithAuthorAndDiff() throws Exception {
        String admin = adminToken();
        String aidana = createUser("aidana", "MANAGER", branchId("ALA"));
        long aidanaId = jdbc.queryForObject("SELECT id FROM managers WHERE login = 'aidana'", Long.class);

        long id = ((Number) read(call(post("/api/orders"), admin, """
                {"client":{"name":"Ерлан","phone":"87771234567"},"branchId":%d,
                 "items":[{"name":"LED","price":10000,"quantity":2}]}
                """.formatted(branchId("ALA"))).andExpect(status().isCreated()), "$.id")).longValue();
        call(post("/api/orders/" + id + "/assign"), admin, "{\"managerId\":null}").andExpect(status().isOk());
        call(post("/api/orders/" + id + "/status").header("X-Request-Id", "req-abc-12345"), aidana,
                "{\"status\":\"PROCESSING\"}").andExpect(status().isOk());
        call(put("/api/orders/" + id + "/items"), aidana, """
                {"items":[{"name":"LED","price":9000,"quantity":2},{"name":"Монтаж","price":5000,"quantity":1}]}
                """).andExpect(status().isOk());

        var revisions = call(get("/api/orders/" + id + "/revisions"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].type").value("ADD"))
                .andExpect(jsonPath("$[0].changes[0]").value("Создан"))
                .andExpect(jsonPath("$[0].snapshot.items.length()").value(1))
                .andExpect(jsonPath("$[2].authorId").value(aidanaId))
                .andExpect(jsonPath("$[2].authorName").value("aidana"))
                .andExpect(jsonPath("$[2].requestId").value("req-abc-12345"))
                .andExpect(jsonPath("$[3].snapshot.total").value(23000.00))
                .andExpect(jsonPath("$[3].snapshot.items.length()").value(2));

        List<String> statusChange = read(revisions, "$[2].changes");
        assertThat(statusChange).contains("Статус: Новый → В работе", "Ответственный: — → aidana");
        List<String> itemsChange = read(revisions, "$[3].changes");
        assertThat(itemsChange).containsExactly("Сумма: 20000.00 → 23000.00", "Состав: 1 поз. → 2 поз.");
        // первая версия по-прежнему видна такой, какой была
        assertThat((Number) read(revisions, "$[0].snapshot.total")).isEqualTo(20000.00);
    }

    @Test
    void webhookOrderHasNoAuthor() throws Exception {
        call(post("/api/integration/site/orders").header("X-Webhook-Secret", WEBHOOK_SECRET), null, """
                {"externalId":"site-1","phone":"87015556677","items":[{"name":"LED","price":1,"quantity":1}]}
                """).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM orders_aud a JOIN revisions r ON r.id = a.rev
                WHERE a.revtype = 0 AND r.manager_id IS NULL""", Long.class)).isEqualTo(1);
    }

    @Test
    void revisionsRespectBranchVisibility() throws Exception {
        String admin = adminToken();
        String astana = createUser("bolat", "MANAGER", branchId("AST"));
        long id = ((Number) read(call(post("/api/orders"), admin, """
                {"client":{"phone":"87771234567"},"branchId":%d,"items":[{"name":"LED","price":1,"quantity":1}]}
                """.formatted(branchId("ALA"))), "$.id")).longValue();

        call(get("/api/orders/" + id + "/revisions"), astana).andExpect(status().isNotFound());
    }
}
