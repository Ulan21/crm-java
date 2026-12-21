package kz.signtech.crm.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import kz.signtech.crm.events.LeadEvents.LeadCreated;
import kz.signtech.crm.events.OrderEvents.OrderCreated;
import kz.signtech.crm.events.OrderEvents.OrderStatusChanged;
import kz.signtech.crm.lead.LeadRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Бизнес-метрики для Grafana. Считаются по доменным событиям ПОСЛЕ коммита:
 * откатившийся заказ не попадёт в график. Метки (теги) — только с небольшим числом значений
 * (источник, филиал, статус): номер заказа в метку класть нельзя, иначе Prometheus захлебнётся.
 *
 * <p>Имена без суффикса «created»: в формате OpenMetrics «_created» зарезервирован (время создания счётчика),
 * и клиент Prometheus молча обрезает его — «crm.orders.created» превращалось в «crm_orders_total».
 */
@Component
class BusinessMetrics implements MeterBinder {

    private final MeterRegistry registry;
    private final LeadRepository leads;
    private final JdbcTemplate jdbc;

    BusinessMetrics(MeterRegistry registry, LeadRepository leads, JdbcTemplate jdbc) {
        this.registry = registry;
        this.leads = leads;
        this.jdbc = jdbc;
    }

    @TransactionalEventListener
    void orderCreated(OrderCreated e) {
        registry.counter("crm.orders.new", "source", e.source(), "branch", branch(e.branchName())).increment();
    }

    @TransactionalEventListener
    void statusChanged(OrderStatusChanged e) {
        registry.counter("crm.orders.status", "to", e.to(), "branch", branch(e.branchName())).increment();
        if ("DONE".equals(e.to()) && e.total() != null) {
            registry.counter("crm.orders.revenue", "branch", branch(e.branchName())).increment(e.total().doubleValue());
        }
    }

    @TransactionalEventListener
    void leadCreated(LeadCreated e) {
        registry.counter("crm.leads.new", "source", e.source(), "branch", branch(e.branchName())).increment();
    }

    /** Значения «прямо сейчас» — считаются при каждом опросе Prometheus (раз в 15 секунд, дешёвые запросы). */
    @Override
    public void bindTo(MeterRegistry r) {
        Gauge.builder("crm.leads.queue", leads, l -> l.queueSize(true, null))
                .description("Заявки, ждущие менеджера")
                .register(r);
        Gauge.builder("crm.outbox.pending", jdbc,
                        j -> j.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Long.class))
                .description("События, ещё не отправленные в Kafka")
                .register(r);
    }

    private static String branch(String name) {
        return name == null ? "none" : name;
    }
}
