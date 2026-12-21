package kz.signtech.crm.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import kz.signtech.crm.dashboard.DashboardDtos.Dashboard;
import kz.signtech.crm.dashboard.DashboardDtos.ManagerRow;
import kz.signtech.crm.dashboard.DashboardDtos.StatusRow;
import kz.signtech.crm.lead.LeadRepository;
import kz.signtech.crm.order.OrderRepository;
import kz.signtech.crm.order.OrderStatus;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.common.config.RedisConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    /** Отчёты считаем по местному времени: «сегодня» в Алматы, а не в UTC. */
    static final ZoneId ZONE = ZoneId.of("Asia/Almaty");

    private final OrderRepository orders;
    private final LeadRepository leads;
    private final Clock clock;

    DashboardService(OrderRepository orders, LeadRepository leads, Clock clock) {
        this.orders = orders;
        this.leads = leads;
        this.clock = clock;
    }

    /**
     * @param from      первый день периода (включительно), по умолчанию — 1-е число текущего месяца
     * @param to        последний день периода (включительно), по умолчанию — сегодня
     * @param branchId  фильтр по филиалу; менеджеру всегда подставляется его филиал
     */
    // Ключ включает видимость пользователя: менеджер Алматы не должен получить закэшированную сводку по всем филиалам
    @Cacheable(cacheNames = RedisConfig.DASHBOARD,
            key = "#from + '|' + #to + '|' + #branchId + '|' + #user.allBranches() + '|' + #user.branchId()")
    public Dashboard build(LocalDate from, LocalDate to, Long branchId, CurrentUser user) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate start = from != null ? from : today.withDayOfMonth(1);
        LocalDate end = to != null ? to : today;
        Long scope = scopeBranch(branchId, user);
        Instant fromTs = start.atStartOfDay(ZONE).toInstant();
        Instant toTs = end.plusDays(1).atStartOfDay(ZONE).toInstant();

        List<StatusRow> byStatus = orders.statsByStatus(fromTs, toTs, scope).stream()
                .map(s -> new StatusRow(s.getStatus(), s.getStatus().label(), s.getCount(), s.getTotal()))
                .sorted((a, b) -> a.status().compareTo(b.status()))
                .toList();
        long total = byStatus.stream().mapToLong(StatusRow::count).sum();
        StatusRow done = byStatus.stream().filter(r -> r.status() == OrderStatus.DONE).findFirst().orElse(null);
        long doneCount = done == null ? 0 : done.count();
        BigDecimal revenue = done == null ? BigDecimal.ZERO : done.total();
        BigDecimal avg = doneCount == 0 ? BigDecimal.ZERO
                : revenue.divide(BigDecimal.valueOf(doneCount), 2, RoundingMode.HALF_UP);

        List<ManagerRow> top = orders.statsByManager(fromTs, toTs, scope).stream()
                .limit(10)
                .map(m -> new ManagerRow(m.getManagerId(), m.getManagerName(), m.getDoneCount(), m.getDoneTotal()))
                .toList();

        long queue = leads.queueSize(scope == null, scope);
        return new Dashboard(fromTs, toTs, scope, total, doneCount, revenue, avg, byStatus, top, queue);
    }

    private static Long scopeBranch(Long requested, CurrentUser user) {
        if (user.allBranches()) {
            return requested;
        }
        if (requested != null && !requested.equals(user.branchId())) {
            throw new AccessDeniedException("Отчёт доступен только по своему филиалу");
        }
        return user.branchId();
    }
}
