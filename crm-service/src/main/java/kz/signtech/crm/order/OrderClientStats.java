package kz.signtech.crm.order;

import kz.signtech.crm.client.ClientStats;
import org.springframework.stereotype.Component;

@Component
class OrderClientStats implements ClientStats {

    private final OrderRepository orders;

    OrderClientStats(OrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public Summary summary(long clientId) {
        OrderRepository.ClientOrderStats s = orders.clientStats(clientId);
        return new Summary(s.getOrdersCount(), s.getDoneTotal(), s.getLastOrderAt());
    }
}
