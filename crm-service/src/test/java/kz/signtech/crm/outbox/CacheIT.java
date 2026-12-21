package kz.signtech.crm.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import kz.signtech.crm.support.IntegrationTest;
import org.junit.jupiter.api.Test;

class CacheIT extends IntegrationTest {

    @Test
    void branchesAreCachedInRedisAndEvictedOnChange() throws Exception {
        jdbc.update("DELETE FROM branches WHERE code = 'BSK'");
        String admin = adminToken();
        call(get("/api/branches"), admin).andExpect(jsonPath("$.length()").value(4));
        assertThat(redisTemplate.keys("crm:branches::*")).isNotEmpty();
        // в Redis — читаемый JSON без имён Java-классов
        String cached = redisTemplate.opsForValue().get("crm:branches::" + version());
        assertThat(cached).contains("\"code\":\"ALA\"").doesNotContain("kz.signtech");

        call(post("/api/branches"), admin, "{\"code\":\"BSK\",\"name\":\"Бишкек\",\"city\":\"Бишкек\"}")
                .andExpect(status().isCreated());

        // версия выросла после коммита: новый филиал виден сразу, а не через час (TTL)
        call(get("/api/branches"), admin).andExpect(jsonPath("$.length()").value(5));
        // даже если кто-то положит старый список под прежней версией — его уже не прочитают
        assertThat(version()).isNotEqualTo("0");
        jdbc.update("DELETE FROM branches WHERE code = 'BSK'");
    }

    private String version() {
        String v = redisTemplate.opsForValue().get("crm:branches:version");
        return v == null ? "0" : v;
    }

    @Test
    void dashboardCacheIsSeparatedByVisibility() throws Exception {
        String admin = adminToken();
        String almaty = createUser("aidana", "MANAGER", branchId("ALA"));
        call(get("/api/dashboard"), admin).andExpect(status().isOk());
        call(get("/api/dashboard"), almaty).andExpect(jsonPath("$.branchId").value(branchId("ALA")));

        assertThat(redisTemplate.keys("crm:dashboard::*")).hasSize(2);
    }
}
