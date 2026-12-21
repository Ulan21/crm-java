package kz.signtech.crm.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import kz.signtech.crm.order.OrderStatus;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record Dashboard(
            Instant from,
            Instant to,
            Long branchId,
            long ordersTotal,
            long ordersDone,
            BigDecimal revenue,
            BigDecimal averageCheck,
            List<StatusRow> byStatus,
            List<ManagerRow> topManagers,
            long leadsInQueue) {
    }

    public record StatusRow(OrderStatus status, String label, long count, BigDecimal total) {
    }

    public record ManagerRow(Long managerId, String managerName, long doneCount, BigDecimal doneTotal) {
    }
}
