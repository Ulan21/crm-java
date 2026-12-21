package kz.signtech.crm.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderFlowIT extends IntegrationTest {

    private String admin;
    private long productId;

    @BeforeEach
    void catalog() throws Exception {
        admin = adminToken();
        productId = ((Number) read(call(post("/api/products"), admin, """
                {"sku":"LED-P10","name":"LED-модуль P10","price":12500}
                """).andExpect(status().isCreated()), "$.id")).longValue();
    }

    @Test
    void fullLifecycleFromNewToDone() throws Exception {
        long id = createOrder(admin, "ALA", "+7 (777) 123-45-67");

        call(get("/api/orders/" + id), admin)
                .andExpect(jsonPath("$.number").value("ST-1000"))
                .andExpect(jsonPath("$.total").value(52000.00))
                .andExpect(jsonPath("$.clientPhone").value("77771234567"))
                .andExpect(jsonPath("$.allowedTransitions.length()").value(2));

        moveTo(id, "PROCESSING").andExpect(status().isOk());
        moveTo(id, "ASSEMBLING").andExpect(status().isOk());
        moveTo(id, "DONE").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("not_paid"));

        call(post("/api/orders/" + id + "/paid"), admin, "{\"paid\":true}").andExpect(status().isOk());
        moveTo(id, "DONE").andExpect(status().isOk()).andExpect(jsonPath("$.allowedTransitions").isEmpty());

        List<String> actions = read(call(get("/api/orders/" + id + "/history"), admin), "$[*].action");
        assertThat(actions).containsExactly("created", "status_changed", "status_changed", "paid", "status_changed");
    }

    @Test
    void illegalTransitionIsRejected() throws Exception {
        long id = createOrder(admin, "ALA", "87771234567");

        moveTo(id, "SHIPPING")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("bad_transition"))
                .andExpect(jsonPath("$.detail").value("Нельзя перевести заказ из «Новый» в «Доставка»"));
    }

    @Test
    void staleVersionGives409() throws Exception {
        long id = createOrder(admin, "ALA", "87771234567");
        call(post("/api/orders/" + id + "/status"), admin, "{\"status\":\"PROCESSING\",\"expectedVersion\":0}")
                .andExpect(status().isOk());

        // второй менеджер работает со старой версией карточки
        call(post("/api/orders/" + id + "/status"), admin, "{\"status\":\"CANCELLED\",\"expectedVersion\":0}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale_data"));
    }

    @Test
    void managersSeeOnlyTheirBranch() throws Exception {
        String almaty = createUser("aidana", "MANAGER", branchId("ALA"));
        String astana = createUser("bolat", "MANAGER", branchId("AST"));
        long almatyOrder = createOrder(admin, "ALA", "87771111111");
        createOrder(admin, "AST", "87772222222");

        call(get("/api/orders"), almaty).andExpect(jsonPath("$.total").value(1));
        call(get("/api/orders"), admin).andExpect(jsonPath("$.total").value(2));
        call(get("/api/orders/" + almatyOrder), astana).andExpect(status().isNotFound());
        call(post("/api/orders/" + almatyOrder + "/comments"), astana, "{\"text\":\"чужой\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void firstManagerToWorkBecomesOwner() throws Exception {
        String aidana = createUser("aidana", "MANAGER", branchId("ALA"));
        long id = createOrder(admin, "ALA", "87771111111");
        call(post("/api/orders/" + id + "/assign"), admin, "{\"managerId\":null}").andExpect(status().isOk());

        call(post("/api/orders/" + id + "/status"), aidana, "{\"status\":\"PROCESSING\"}")
                .andExpect(jsonPath("$.managerName").value("aidana"));
    }

    @Test
    void searchByPhoneInAnyFormat() throws Exception {
        createOrder(admin, "ALA", "+7 777 123 45 67");
        createOrder(admin, "ALA", "87019998877");

        call(get("/api/orders").param("q", "8 777 123"), admin).andExpect(jsonPath("$.total").value(1));
        call(get("/api/orders").param("q", "ST-100"), admin).andExpect(jsonPath("$.total").value(2));
        call(get("/api/clients").param("q", "8777123"), admin).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void sameClientIsReusedByPhone() throws Exception {
        createOrder(admin, "ALA", "+7 777 123 45 67");
        createOrder(admin, "ALA", "8 (777) 123-45-67");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM clients", Long.class)).isEqualTo(1);
        long clientId = jdbc.queryForObject("SELECT id FROM clients", Long.class);
        call(get("/api/clients/" + clientId), admin).andExpect(jsonPath("$.ordersCount").value(2));
    }

    @Test
    void trashAndRestore() throws Exception {
        long id = createOrder(admin, "ALA", "87771111111");
        String manager = createUser("aidana", "MANAGER", branchId("ALA"));

        call(delete("/api/orders/" + id), manager).andExpect(status().isForbidden());
        call(delete("/api/orders/" + id), admin).andExpect(status().isNoContent());
        call(get("/api/orders/" + id), admin).andExpect(status().isNotFound());
        call(get("/api/trash/orders"), admin).andExpect(jsonPath("$.total").value(1));

        call(post("/api/trash/orders/" + id + "/restore"), admin).andExpect(status().isOk());
        call(get("/api/orders/" + id), admin).andExpect(status().isOk());
    }

    @Test
    void itemsValidation() throws Exception {
        call(post("/api/orders"), admin, """
                {"client":{"phone":"87771111111"},"items":[]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.items").exists());

        call(post("/api/orders"), admin, """
                {"client":{"phone":"87771111111"},"items":[{"name":"Без цены","quantity":1}]}
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("item_invalid"));
    }

    @Test
    void dashboardCountsRevenueOfDoneOrders() throws Exception {
        long done = createOrder(admin, "ALA", "87771111111");
        createOrder(admin, "AST", "87772222222");
        moveTo(done, "PROCESSING");
        moveTo(done, "ASSEMBLING");
        call(post("/api/orders/" + done + "/paid"), admin, "{\"paid\":true}");
        moveTo(done, "DONE");

        call(get("/api/dashboard"), admin)
                .andExpect(jsonPath("$.ordersTotal").value(2))
                .andExpect(jsonPath("$.ordersDone").value(1))
                .andExpect(jsonPath("$.revenue").value(52000.00))
                .andExpect(jsonPath("$.topManagers[0].managerName").value("Администратор"));

        String astana = createUser("bolat", "MANAGER", branchId("AST"));
        call(get("/api/dashboard"), astana).andExpect(jsonPath("$.ordersTotal").value(1))
                .andExpect(jsonPath("$.revenue").value(0));
    }

    private long createOrder(String token, String branchCode, String phone) throws Exception {
        Number id = read(call(post("/api/orders"), token, """
                {"client":{"name":"Ерлан","phone":"%s"},"branchId":%d,"deliveryType":"COURIER","address":"Абая 1",
                 "items":[{"productId":%d,"quantity":4},{"name":"Доставка","price":2000,"quantity":1}]}
                """.formatted(phone, branchId(branchCode), productId)).andExpect(status().isCreated()), "$.id");
        return id.longValue();
    }

    private org.springframework.test.web.servlet.ResultActions moveTo(long id, String status) throws Exception {
        return call(post("/api/orders/" + id + "/status"), admin, "{\"status\":\"" + status + "\"}");
    }

    @Test
    void itemsCanBeReplacedWhileEditable() throws Exception {
        long id = createOrder(admin, "ALA", "87771111111");
        call(put("/api/orders/" + id + "/items"), admin, """
                {"items":[{"productId":%d,"quantity":1,"price":11000}]}
                """.formatted(productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(11000.00));
    }
}
