package kz.signtech.crm.integration;

import java.util.List;
import java.util.Optional;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.client.ClientService;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.integration.SitePayloads.Accepted;
import kz.signtech.crm.integration.SitePayloads.SiteOrder;
import kz.signtech.crm.order.Order;
import kz.signtech.crm.order.OrderDtos.ItemRequest;
import kz.signtech.crm.order.OrderRepository;
import kz.signtech.crm.order.OrderService;
import kz.signtech.crm.order.OrderService.NewOrder;
import kz.signtech.crm.product.ProductRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Импорт заказа с сайта в одной транзакции. Идемпотентность — по externalId. */
@Component
class SiteOrderImporter {

    private final OrderRepository orders;
    private final OrderService orderService;
    private final ClientService clients;
    private final BranchService branches;
    private final ProductRepository products;

    SiteOrderImporter(OrderRepository orders, OrderService orderService, ClientService clients,
            BranchService branches, ProductRepository products) {
        this.orders = orders;
        this.orderService = orderService;
        this.clients = clients;
        this.branches = branches;
        this.products = products;
    }

    @Transactional
    Accepted importOrder(SiteOrder p) {
        Optional<Order> existing = orders.findByExternalId(p.externalId());
        if (existing.isPresent()) {
            return new Accepted(existing.get().getId(), false);
        }
        Branch branch = p.branchCode() == null ? null : branches.findByCode(p.branchCode()).orElse(null);
        Client client = clients.findOrCreate(p.customerName(), p.phone(), p.email(), p.city(), branch);
        List<ItemRequest> items = p.items().stream()
                .map(i -> new ItemRequest(productId(i), i.name(), i.price(), i.quantity()))
                .toList();
        SalesChannel source = p.source() == null ? SalesChannel.SITE : p.source();
        Order order = orderService.createInternal(new NewOrder(client, branch, source, p.deliveryType(), p.address(),
                p.comment(), items, null, p.externalId()), null);
        return new Accepted(order.getId(), true);
    }

    private Long productId(SitePayloads.SiteOrderItem i) {
        Optional<Long> byGuid = i.externalId() == null ? Optional.empty()
                : products.findByExternalId(i.externalId()).map(pr -> pr.getId());
        return byGuid.or(() -> i.sku() == null ? Optional.empty()
                : products.findBySkuIgnoreCase(i.sku()).map(pr -> pr.getId())).orElse(null);
    }

    @Transactional(readOnly = true)
    Optional<Accepted> findExisting(String externalId) {
        return orders.findByExternalId(externalId).map(o -> new Accepted(o.getId(), false));
    }
}
