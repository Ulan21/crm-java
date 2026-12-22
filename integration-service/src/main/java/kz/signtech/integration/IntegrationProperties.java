package kz.signtech.integration;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("integration")
public record IntegrationProperties(String jwtSecret, String webhookSecret, Crm crm, OneC onec, Bitrix bitrix) {

    public record Crm(String baseUrl, String internalToken) {
    }

    public record OneC(String url, String user, String password, String priceType, String stockAccount,
            @DefaultValue List<String> warehouses, @DefaultValue("-") String catalogCron,
            @DefaultValue("-") String stockCron) {

        public boolean configured() {
            return url != null && !url.isBlank() && user != null && !user.isBlank();
        }
    }

    public record Bitrix(boolean enabled, String url, String user, String password,
            @DefaultValue Map<String, String> sites, @DefaultValue List<Long> formIds,
            @DefaultValue("-") String reconcileCron) {
    }
}
