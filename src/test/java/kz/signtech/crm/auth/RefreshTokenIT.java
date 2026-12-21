package kz.signtech.crm.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class RefreshTokenIT extends IntegrationTest {

    @Test
    void refreshRotatesToken() throws Exception {
        createUser("rotor", "MANAGER", branchId("ALA"));
        String first = refreshTokenOf(loginRaw("rotor", "password1"));

        ResultActions refreshed = refresh(first).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.user.login").value("rotor"));
        String second = read(refreshed, "$.refreshToken");

        assertThat(second).isNotEqualTo(first);
        refresh(second).andExpect(status().isOk());
    }

    /** Старый токен предъявили второй раз — значит его украли. Отзывается вся цепочка, включая новый. */
    @Test
    void reuseOfRotatedTokenKillsWholeChain() throws Exception {
        createUser("victim", "MANAGER", branchId("ALA"));
        String stolen = refreshTokenOf(loginRaw("victim", "password1"));
        String legit = read(refresh(stolen), "$.refreshToken");

        refresh(stolen).andExpect(status().isUnauthorized());
        refresh(legit).andExpect(status().isUnauthorized());
    }

    @Test
    void otherDevicesSurviveReuseOnOneDevice() throws Exception {
        createUser("twodev", "MANAGER", branchId("ALA"));
        String phone = refreshTokenOf(loginRaw("twodev", "password1"));
        String laptop = refreshTokenOf(loginRaw("twodev", "password1"));
        refresh(phone);
        refresh(phone).andExpect(status().isUnauthorized());

        refresh(laptop).andExpect(status().isOk());
    }

    @Test
    void logoutRevokesToken() throws Exception {
        createUser("bye", "MANAGER", branchId("ALA"));
        String token = refreshTokenOf(loginRaw("bye", "password1"));

        call(post("/api/auth/logout"), null, body(token)).andExpect(status().isNoContent());
        refresh(token).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeLogsOutEverywhere() throws Exception {
        String access = createUser("pwd2", "MANAGER", branchId("ALA"));
        String other = refreshTokenOf(loginRaw("pwd2", "password1"));

        call(post("/api/auth/password"), access, """
                {"currentPassword":"password1","newPassword":"new-password-2"}
                """).andExpect(status().isNoContent());

        refresh(other).andExpect(status().isUnauthorized());
    }

    @Test
    void adminResetLogsOutEverywhere() throws Exception {
        createUser("reset", "MANAGER", branchId("ALA"));
        String token = refreshTokenOf(loginRaw("reset", "password1"));
        long id = jdbc.queryForObject("SELECT id FROM managers WHERE login = 'reset'", Long.class);

        call(post("/api/managers/" + id + "/password"), adminToken(), "{\"password\":\"brand-new-pass\"}")
                .andExpect(status().isNoContent());

        refresh(token).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIs401() throws Exception {
        refresh("not-a-real-token").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("bad_credentials"));
    }

    @Test
    void bruteForceIsThrottled() throws Exception {
        createUser("brute", "MANAGER", branchId("ALA"));
        for (int i = 0; i < 5; i++) {
            call(post("/api/auth/login"), null, "{\"login\":\"brute\",\"password\":\"wrong" + i + "\"}")
                    .andExpect(status().isUnauthorized());
        }
        // даже верный пароль теперь не принимается
        call(post("/api/auth/login"), null, "{\"login\":\"Brute\",\"password\":\"password1\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("too_many_attempts"));
    }

    private ResultActions loginRaw(String login, String password) throws Exception {
        return call(post("/api/auth/login"), null,
                "{\"login\":\"%s\",\"password\":\"%s\"}".formatted(login, password)).andExpect(status().isOk());
    }

    private ResultActions refresh(String token) throws Exception {
        return call(post("/api/auth/refresh"), null, body(token));
    }

    private static String refreshTokenOf(ResultActions login) throws Exception {
        return read(login, "$.refreshToken");
    }

    private static String body(String token) {
        return "{\"refreshToken\":\"" + token + "\"}";
    }
}
