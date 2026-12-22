package kz.signtech.integration.site;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kz.signtech.integration.IntegrationProperties;
import kz.signtech.integration.crm.CrmClient;
import kz.signtech.integration.runs.SyncRuns;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.databind.JsonNode;

/**
 * Заказы и заявки сайта → CRM. Две дороги, как в боевой CRM:
 * <ul>
 *   <li>сайт сразу после оформления зовёт вебхук «подтяни заказ N» (быстро, но может не дойти);</li>
 *   <li>сверка по расписанию забирает всё, что новее курсора (страховка от потерянных вебхуков).</li>
 * </ul>
 * Повтор безопасен: CRM узнаёт заказ по externalId «bitrix-N» и второй раз его не создаёт.
 */
public class SiteSync {

    private static final Logger log = LoggerFactory.getLogger(SiteSync.class);

    private final BitrixDb bitrix;
    private final CrmClient crm;
    private final JdbcTemplate own;
    private final SyncRuns runs;
    private final IntegrationProperties.Bitrix config;

    public SiteSync(BitrixDb bitrix, CrmClient crm, JdbcTemplate own, SyncRuns runs, IntegrationProperties.Bitrix config) {
        this.bitrix = bitrix;
        this.crm = crm;
        this.own = own;
        this.runs = runs;
        this.config = config;
    }

    public enum Outcome { CREATED, EXISTED, SKIPPED, REJECTED }

    /** Один заказ. SKIPPED — не наш сайт или нет такого заказа; REJECTED — CRM отказалась (нет телефона и т.п.). */
    public Outcome syncOrder(long id) {
        var order = bitrix.order(id).orElse(null);
        if (order == null || !config.sites().containsKey(order.lid())) {
            return Outcome.SKIPPED;
        }
        var user = order.userId() == null ? null : bitrix.user(order.userId()).orElse(null);
        Map<String, Object> payload = SiteMapping.order(order, bitrix.orderProps(id), user,
                bitrix.paySystem(id).orElse(null), bitrix.delivery(id).orElse(null), bitrix.basket(id),
                config.sites().get(order.lid()));
        return send(() -> crm.postSiteOrder(payload), "заказ " + id);
    }

    public Outcome syncForm(long id) {
        var r = bitrix.formResult(id).orElse(null);
        if (r == null || (!config.formIds().isEmpty() && !config.formIds().contains(r.formId()))) {
            return Outcome.SKIPPED;
        }
        return send(() -> crm.postSiteLead(SiteMapping.lead(r, bitrix.formAnswers(id))), "заявка " + id);
    }

    /** Сверка: всё, что новее курсора. Курсор двигается только за обработанным — упали посередине, продолжим с места. */
    public Map<String, Object> reconcile(String trigger) {
        return runs.run("SITE_RECONCILE", trigger, () -> {
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("orders", walk("ORDER", bitrix.orderIdsAfter(cursor("ORDER"), new ArrayList<>(config.sites().keySet())),
                    this::syncOrder));
            stats.put("leads", walk("FORM", bitrix.formResultIdsAfter(cursor("FORM"), config.formIds()), this::syncForm));
            return stats;
        });
    }

    @Scheduled(cron = "${integration.bitrix.reconcile-cron:-}", zone = "Asia/Almaty")
    void reconcileBySchedule() {
        reconcile("SCHEDULE");
    }

    private Map<Outcome, Integer> walk(String kind, List<Long> ids, java.util.function.LongFunction<Outcome> sync) {
        Map<Outcome, Integer> counts = new LinkedHashMap<>();
        for (long id : ids) {
            Outcome o = sync.apply(id);
            counts.merge(o, 1, Integer::sum);
            own.update("UPDATE site_cursor SET last_id = GREATEST(last_id, ?) WHERE kind = ?", id, kind);
        }
        return counts;
    }

    private long cursor(String kind) {
        return own.queryForObject("SELECT last_id FROM site_cursor WHERE kind = ?", Long.class, kind);
    }

    /**
     * 4xx от CRM — данные заказа не проходят проверку (например, клиент не указал телефон): повтор не поможет,
     * пропускаем с записью в лог. 5xx и сеть — пробрасываем: сверка остановится и продолжит с этого места.
     */
    private Outcome send(java.util.function.Supplier<JsonNode> call, String what) {
        try {
            JsonNode res = call.get();
            return res != null && res.path("created").asBoolean(false) ? Outcome.CREATED : Outcome.EXISTED;
        } catch (HttpClientErrorException e) {
            log.warn("CRM не приняла {}: {} {}", what, e.getStatusCode().value(), e.getResponseBodyAsString());
            return Outcome.REJECTED;
        }
    }
}
