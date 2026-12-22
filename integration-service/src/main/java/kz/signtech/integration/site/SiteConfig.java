package kz.signtech.integration.site;

import com.zaxxer.hikari.HikariDataSource;
import kz.signtech.integration.IntegrationProperties;
import kz.signtech.integration.crm.CrmClient;
import kz.signtech.integration.runs.SyncRuns;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Подключение к базе сайта — только если включено (BITRIX_ENABLED). Отдельный маленький пул,
 * только чтение: сервис не должен ни писать в базу сайта, ни занимать её соединения.
 */
@Configuration
@ConditionalOnProperty(name = "integration.bitrix.enabled", havingValue = "true")
class SiteConfig {

    /**
     * Пул не объявляем бином DataSource: тогда Spring Boot решил бы, что основной DataSource уже есть,
     * и не создал бы базу самого сервиса.
     */
    @Bean(destroyMethod = "close")
    BitrixDb bitrixDb(IntegrationProperties props) {
        var ds = new HikariDataSource();
        ds.setJdbcUrl(props.bitrix().url());
        ds.setUsername(props.bitrix().user());
        ds.setPassword(props.bitrix().password());
        ds.setMaximumPoolSize(2);
        ds.setReadOnly(true);
        ds.setPoolName("bitrix");
        return new BitrixDb(new JdbcTemplate(ds), ds);
    }

    @Bean
    SiteSync siteSync(BitrixDb bitrix, CrmClient crm, JdbcTemplate jdbcTemplate, SyncRuns runs, IntegrationProperties props) {
        return new SiteSync(bitrix, crm, jdbcTemplate, runs, props.bitrix());
    }
}
