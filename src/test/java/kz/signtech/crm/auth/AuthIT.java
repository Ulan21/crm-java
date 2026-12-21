package kz.signtech.crm.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class AuthIT extends IntegrationTest {

    @Test
    void loginReturnsTokenAndProfile() throws Exception {
        call(post("/api/auth/login"), null, """
                {"login":"ADMIN","password":"%s"}
                """.formatted(ADMIN_PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.roleCode").value("ADMIN"))
                .andExpect(jsonPath("$.user.sections.length()").value(7));
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        call(post("/api/auth/login"), null, "{\"login\":\"admin\",\"password\":\"nope\"}")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("bad_credentials"));
    }

    @Test
    void apiRequiresToken() throws Exception {
        call(get("/api/orders"), null).andExpect(status().isUnauthorized());
        call(get("/api/orders"), "garbage.token.value").andExpect(status().isUnauthorized());
    }

    @Test
    void sectionsAreEnforced() throws Exception {
        String manager = createUser("aidana", "MANAGER", branchId("ALA"));

        call(get("/api/orders"), manager).andExpect(status().isOk());
        call(get("/api/managers"), manager).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("forbidden"));
        call(get("/api/trash/orders"), manager).andExpect(status().isForbidden());
    }

    @Test
    void deactivatedUserIsLockedOutImmediately() throws Exception {
        String token = createUser("leaver", "MANAGER", branchId("ALA"));
        call(get("/api/auth/me"), token).andExpect(status().isOk());

        long id = jdbc.queryForObject("SELECT id FROM managers WHERE login = 'leaver'", Long.class);
        call(put("/api/managers/" + id), adminToken(), """
                {"fullName":"leaver","branchId":%d,"roleCode":"MANAGER","active":false}
                """.formatted(branchId("ALA")))
                .andExpect(status().isOk());

        // токен ещё не истёк, но учётка отключена
        call(get("/api/auth/me"), token).andExpect(status().isUnauthorized());
    }

    @Test
    void managerRoleRequiresBranch() throws Exception {
        call(post("/api/managers"), adminToken(), """
                {"login":"nobranch","password":"password1","fullName":"X","roleCode":"MANAGER"}
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("branch_required"));
    }

    @Test
    void changePassword() throws Exception {
        String token = createUser("pwd", "MANAGER", branchId("ALA"));
        call(post("/api/auth/password"), token, """
                {"currentPassword":"password1","newPassword":"new-password-2"}
                """).andExpect(status().isNoContent());

        login("pwd", "new-password-2");
    }
}
