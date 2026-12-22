package kz.signtech.integration.onec;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import kz.signtech.integration.IntegrationProperties;
import kz.signtech.integration.crm.CrmClient;
import kz.signtech.integration.crm.CrmClient.CatalogItem;
import kz.signtech.integration.runs.SyncRuns;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Обмен с 1С: 1С — источник правды по номенклатуре, ценам и остаткам. Выгрузка — снимок целиком,
 * CRM сама решает, что создать, обновить или снять с продажи.
 *
 * <p>Расписание по умолчанию выключено («-»): чтобы не нагружать базу 1С, обмен запускают вручную;
 * в боевой CRM каталог — раз в сутки, остатки — раз в 10 минут (ONEC_CATALOG_CRON, ONEC_STOCK_CRON).
 */
@Service
public class OneCSync {

    private static final ZoneId ALMATY = ZoneId.of("Asia/Almaty");

    private final OneCCatalog catalog;
    private final CatalogExclusions exclusions;
    private final OneCStock stock;
    private final CrmClient crm;
    private final SyncRuns runs;
    private final Clock clock;

    OneCSync(OneCCatalog catalog, CatalogExclusions exclusions, OneCStock stock, CrmClient crm, SyncRuns runs, Clock clock) {
        this.catalog = catalog;
        this.exclusions = exclusions;
        this.stock = stock;
        this.crm = crm;
        this.runs = runs;
        this.clock = clock;
    }

    public Map<String, Object> syncCatalog(String trigger) {
        return runs.run("ONEC_CATALOG", trigger, () -> {
            var all = catalog.load();
            var excluded = exclusions.all();
            // исключённые менеджерами в снимок не идут — CRM держит их снятыми с продажи
            var items = all.stream().filter(i -> !excluded.contains(i.externalId().toLowerCase()))
                    .map(i -> new CatalogItem(i.externalId(), i.sku(), i.name(), i.group(), i.price())).toList();
            JsonNode res = crm.putCatalog(items);
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("from1c", all.size());
            stats.put("excluded", all.size() - items.size());
            res.properties().forEach(e -> stats.put(e.getKey(), e.getValue().asInt()));
            return stats;
        });
    }

    public Map<String, Object> syncStock(String trigger) {
        return runs.run("ONEC_STOCK", trigger, () -> {
            Instant now = Instant.now(clock);
            var snapshot = stock.load(LocalDate.ofInstant(now, ALMATY));
            JsonNode res = crm.putStock(snapshot.quantities(), now);
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("rowsRead", snapshot.rowsRead());
            stats.put("inStock", snapshot.quantities().size());
            stats.put("crmProducts", res.path("products").asInt());
            return stats;
        });
    }

    @Scheduled(cron = "${integration.onec.catalog-cron:-}", zone = "Asia/Almaty")
    void catalogBySchedule() {
        syncCatalog("SCHEDULE");
    }

    @Scheduled(cron = "${integration.onec.stock-cron:-}", zone = "Asia/Almaty")
    void stockBySchedule() {
        syncStock("SCHEDULE");
    }

    @Configuration
    static class OneCConfig {

        @Bean
        ODataClient odataClient(IntegrationProperties props) {
            return new ODataClient(props.onec());
        }

        @Bean
        OneCCatalog oneCCatalog(ODataClient odata, IntegrationProperties props) {
            return new OneCCatalog(odata, props.onec());
        }

        @Bean
        OneCStock oneCStock(ODataClient odata, IntegrationProperties props) {
            return new OneCStock(odata, props.onec());
        }
    }
}
