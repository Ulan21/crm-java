package kz.signtech.chat;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("chat")
public record ChatProperties(
        String jwtSecret,
        @DefaultValue("24") int sessionHours,
        @DefaultValue("6h") Duration reopenKeep,
        @DefaultValue("10m") Duration answerSla,
        @DefaultValue List<String> employeePhones,
        ChatApp chatapp,
        Outbound outbound) {

    public record ChatApp(String baseUrl, String email, String password, String appId, String licenseId,
            @DefaultValue("grWhatsApp") String messenger, String webhookSecret, long channelId) {

        /** Без учётки ChatApp сообщения не уходят наружу, а пишутся в лог (локально и на демо). */
        public boolean sendingEnabled() {
            return notBlank(email) && notBlank(password) && notBlank(appId);
        }

        private static boolean notBlank(String s) {
            return s != null && !s.isBlank();
        }
    }

    public record Outbound(@DefaultValue("20") int batchSize, @DefaultValue("5") int maxAttempts) {
    }

    /** Сотрудник ли это (сравнение по последним 10 цифрам, как в CRM). */
    public boolean isEmployee(String phone) {
        String key = last10(phone);
        return key != null && employeePhones.stream().map(ChatProperties::last10).anyMatch(key::equals);
    }

    public static String last10(String phone) {
        if (phone == null) {
            return null;
        }
        String d = phone.replaceAll("\\D", "");
        return d.length() < 10 ? null : d.substring(d.length() - 10);
    }
}
