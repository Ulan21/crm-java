package kz.signtech.crm.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class LeadQueueIT extends IntegrationTest {

    @Test
    void queueIsPerBranchAndFifo() throws Exception {
        String almaty = createUser("aidana", "MANAGER", branchId("ALA"));
        String astana = createUser("bolat", "MANAGER", branchId("AST"));
        siteLead("form-1", "ALA");
        siteLead("form-2", "ALA");

        call(get("/api/leads/queue"), almaty).andExpect(jsonPath("$.waiting").value(2));
        call(get("/api/leads/queue"), astana).andExpect(jsonPath("$.waiting").value(0));

        call(post("/api/leads/queue/next"), almaty).andExpect(jsonPath("$.externalId").value("form-1"));
        call(post("/api/leads/queue/next"), almaty).andExpect(jsonPath("$.externalId").value("form-2"));
        call(post("/api/leads/queue/next"), almaty).andExpect(status().isNoContent());
    }

    /** Главный тест очереди: десять менеджеров одновременно жмут «Взять» — ни одна заявка не достаётся двоим. */
    @Test
    void concurrentTakeNeverGivesSameLeadTwice() throws Exception {
        int managers = 10;
        int leads = 6;
        for (int i = 0; i < leads; i++) {
            siteLead("lead-" + i, "ALA");
        }
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < managers; i++) {
            tokens.add(createUser("mgr" + i, "MANAGER", branchId("ALA")));
        }

        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(managers)) {
            for (String token : tokens) {
                Callable<String> task = () -> {
                    start.await();
                    var response = call(post("/api/leads/queue/next"), token).andReturn().getResponse();
                    return response.getStatus() == 200
                            ? JsonPath.read(response.getContentAsString(StandardCharsets.UTF_8), "$.externalId")
                            : null;
                };
                results.add(pool.submit(task));
            }
            start.countDown();

            Set<String> taken = new HashSet<>();
            int empty = 0;
            for (Future<String> f : results) {
                String id = f.get();
                if (id == null) {
                    empty++;
                } else {
                    assertThat(taken.add(id)).as("заявку %s выдали дважды", id).isTrue();
                }
            }
            assertThat(taken).hasSize(leads);
            assertThat(empty).isEqualTo(managers - leads);
        }
    }

    @Test
    void convertCreatesOrderAndClient() throws Exception {
        String admin = adminToken();
        String aidana = createUser("aidana", "MANAGER", branchId("ALA"));
        siteLead("form-1", "ALA");
        long leadId = ((Number) read(call(post("/api/leads/queue/next"), aidana), "$.id")).longValue();

        call(post("/api/leads/" + leadId + "/convert"), aidana, """
                {"items":[{"name":"Монтаж","price":50000,"quantity":1}]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONVERTED"))
                .andExpect(jsonPath("$.orderId").isNumber());

        call(get("/api/orders"), admin)
                .andExpect(jsonPath("$.items[0].source").value("SITE"))
                .andExpect(jsonPath("$.items[0].clientName").value("Сауле"))
                .andExpect(jsonPath("$.items[0].managerName").value("aidana"));
    }

    @Test
    void otherManagerCannotConvertSomeoneElsesLead() throws Exception {
        String aidana = createUser("aidana", "MANAGER", branchId("ALA"));
        String asel = createUser("asel", "MANAGER", branchId("ALA"));
        siteLead("form-1", "ALA");
        long leadId = ((Number) read(call(post("/api/leads/queue/next"), aidana), "$.id")).longValue();

        call(post("/api/leads/" + leadId + "/convert"), asel, """
                {"items":[{"name":"Монтаж","price":1,"quantity":1}]}
                """).andExpect(status().isForbidden());
        call(post("/api/leads/" + leadId + "/release"), aidana).andExpect(jsonPath("$.status").value("NEW"));
        call(post("/api/leads/queue/next"), asel).andExpect(jsonPath("$.id").value(leadId));
    }

    private void siteLead(String externalId, String branch) throws Exception {
        call(post("/api/integration/site/leads").header("X-Webhook-Secret", WEBHOOK_SECRET), null, """
                {"externalId":"%s","name":"Сауле","phone":"87012223344","branchCode":"%s","formName":"Обратный звонок"}
                """.formatted(externalId, branch))
                .andExpect(status().isCreated());
        Thread.sleep(2); // разные created_at — порядок очереди детерминирован
    }
}
