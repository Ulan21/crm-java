package kz.signtech.crm.order;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.client.ClientService;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerService;
import kz.signtech.crm.order.OrderDtos.ChangeStatusRequest;
import kz.signtech.crm.order.OrderDtos.ClientRef;
import kz.signtech.crm.order.OrderDtos.CreateOrderRequest;
import kz.signtech.crm.order.OrderDtos.ItemRequest;
import kz.signtech.crm.order.OrderDtos.OrderDto;
import kz.signtech.crm.order.OrderDtos.OrderFilter;
import kz.signtech.crm.order.OrderDtos.OrderSummaryDto;
import kz.signtech.crm.order.OrderDtos.UpdateOrderRequest;
import kz.signtech.crm.events.OrderEvents.OrderAssigned;
import kz.signtech.crm.events.OrderEvents.OrderCreated;
import kz.signtech.crm.events.OrderEvents.OrderStatusChanged;
import kz.signtech.crm.product.Product;
import kz.signtech.crm.product.ProductService;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.security.Section;
import kz.signtech.crm.timeline.EntityType;
import kz.signtech.crm.timeline.HistoryService;
import kz.signtech.crm.timeline.TimelineTarget;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OrderService implements TimelineTarget {

    private final OrderRepository orders;
    private final ClientService clients;
    private final BranchService branches;
    private final ProductService products;
    private final ManagerService managers;
    private final HistoryService history;
    private final OrderMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public OrderService(OrderRepository orders, ClientService clients, BranchService branches,
            ProductService products, ManagerService managers, HistoryService history, OrderMapper mapper,
            ApplicationEventPublisher events, Clock clock) {
        this.orders = orders;
        this.clients = clients;
        this.branches = branches;
        this.products = products;
        this.managers = managers;
        this.history = history;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    // ---------- Чтение ----------

    public PageResponse<OrderSummaryDto> list(OrderFilter f, Pageable pageable, CurrentUser user) {
        Specification<Order> spec = OrderSpecs.notDeleted()
                .and(OrderSpecs.visibleTo(user))
                .and(OrderSpecs.statusIn(f.status()))
                .and(OrderSpecs.managerIs(f.managerId()))
                .and(OrderSpecs.unassigned(f.unassigned()))
                .and(OrderSpecs.branchIs(f.branchId()))
                .and(OrderSpecs.clientIs(f.clientId()))
                .and(OrderSpecs.createdBetween(f.from(), f.to()))
                .and(OrderSpecs.search(f.q()));
        return PageResponse.of(orders.findAll(spec, pageable), mapper::toSummary);
    }

    public OrderDto get(long id, CurrentUser user) {
        return mapper.toDto(visible(id, user));
    }

    // ---------- Создание ----------

    @Transactional
    public OrderDto create(CreateOrderRequest req, CurrentUser user) {
        Branch branch = branchForUser(req.branchId(), user);
        Client client = resolveClient(req.client(), branch);
        SalesChannel source = req.source() == null ? SalesChannel.MANUAL : req.source();
        Order order = createInternal(new NewOrder(client, branch, source, req.deliveryType(), req.address(),
                req.customerComment(), req.items(), managers.get(user.id()), null), user.id());
        return mapper.toDto(order);
    }

    /** Общая точка создания: ручной заказ, конвертация заявки, вебхук сайта. */
    @Transactional
    public Order createInternal(NewOrder n, Long actorId) {
        Order order = new Order("ST-" + orders.nextNumber(), n.source(), n.client(), n.branch());
        order.updateDelivery(n.deliveryType() == null ? DeliveryType.PICKUP : n.deliveryType(), n.address(),
                n.customerComment());
        order.replaceItems(buildItems(n.items()));
        if (n.manager() != null) {
            order.assignTo(n.manager());
        }
        if (n.externalId() != null) {
            order.linkExternal(n.externalId());
        }
        orders.save(order);
        history.record(EntityType.ORDER, order.getId(), actorId, "created",
                "Источник: " + n.source() + ", сумма: " + order.getTotal());
        events.publishEvent(new OrderCreated(order.getId(), order.getNumber(),
                n.branch() == null ? null : n.branch().getId(), n.branch() == null ? null : n.branch().getName(),
                order.getTotal(), n.source().name(),
                n.externalId() != null));
        return order;
    }

    /** Параметры нового заказа. */
    public record NewOrder(Client client, Branch branch, SalesChannel source, DeliveryType deliveryType,
            String address, String customerComment, List<ItemRequest> items, Manager manager, String externalId) {
    }

    // ---------- Изменение ----------

    @Transactional
    public OrderDto update(long id, UpdateOrderRequest req, CurrentUser user) {
        Order order = visible(id, user);
        checkVersion(order, req.expectedVersion());
        order.updateDelivery(req.deliveryType(), blankToNull(req.address()), blankToNull(req.customerComment()));
        if (req.branchId() != null && !Objects.equals(idOf(order.getBranch()), req.branchId())) {
            if (!user.allBranches()) {
                throw new AccessDeniedException("Переносить заказ в другой филиал может только руководитель");
            }
            order.moveToBranch(branches.get(req.branchId()));
            history.record(EntityType.ORDER, id, user.id(), "branch_changed", "Филиал #" + req.branchId());
        }
        history.record(EntityType.ORDER, id, user.id(), "updated", null);
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto replaceItems(long id, List<ItemRequest> items, Long expectedVersion, CurrentUser user) {
        Order order = visible(id, user);
        checkVersion(order, expectedVersion);
        BigDecimal before = order.getTotal();
        order.replaceItems(buildItems(items));
        history.record(EntityType.ORDER, id, user.id(), "items_changed",
                "Сумма: " + before + " → " + order.getTotal());
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto changeStatus(long id, ChangeStatusRequest req, CurrentUser user) {
        Order order = visible(id, user);
        checkVersion(order, req.expectedVersion());
        OrderStatus from = order.getStatus();
        if (from == req.status()) {
            return mapper.toDto(order);
        }
        order.changeStatus(req.status());
        // Кто первым взял заказ в работу — тот и ответственный
        if (order.getManager() == null && req.status() != OrderStatus.CANCELLED) {
            order.assignTo(managers.get(user.id()));
        }
        String details = from.label() + " → " + req.status().label()
                + (req.reason() == null || req.reason().isBlank() ? "" : ". Причина: " + req.reason().trim());
        history.record(EntityType.ORDER, id, user.id(), "status_changed", details);
        events.publishEvent(new OrderStatusChanged(id, order.getNumber(), from.name(), req.status().name(), user.id(),
                order.getTotal(), order.getBranch() == null ? null : order.getBranch().getName()));
        return mapper.toDto(order);
    }

    /**
     * Назначение ответственного. Менеджер может только взять свободный заказ себе,
     * руководитель — назначить любого, кто видит филиал заказа.
     */
    @Transactional
    public OrderDto assign(long id, Long managerId, CurrentUser user) {
        Order order = visible(id, user);
        if (!user.allBranches()) {
            boolean takingFree = Objects.equals(managerId, user.id()) && order.getManager() == null;
            if (!takingFree) {
                throw new AccessDeniedException("Менеджер может только взять свободный заказ себе");
            }
        }
        Manager target = null;
        if (managerId != null) {
            target = managers.get(managerId);
            if (!target.isActive()) {
                throw new BusinessException("manager_inactive", "Сотрудник отключён");
            }
            boolean seesBranch = target.getRole().isAllBranches() || order.getBranch() == null
                    || Objects.equals(idOf(target.getBranch()), order.getBranch().getId());
            if (!seesBranch) {
                throw new BusinessException("manager_wrong_branch", "Сотрудник не работает в филиале заказа");
            }
        }
        order.assignTo(target);
        history.record(EntityType.ORDER, id, user.id(), "assigned",
                target == null ? "Снят ответственный" : "Ответственный: " + target.getFullName());
        events.publishEvent(new OrderAssigned(id, order.getNumber(), managerId, user.id()));
        return mapper.toDto(order);
    }

    @Transactional
    public OrderDto setPaid(long id, boolean paid, CurrentUser user) {
        Order order = visible(id, user);
        if (order.isPaid() != paid) {
            order.markPaid(paid);
            history.record(EntityType.ORDER, id, user.id(), paid ? "paid" : "unpaid", null);
        }
        return mapper.toDto(order);
    }

    // ---------- Корзина ----------

    @Transactional
    public void delete(long id, CurrentUser user) {
        requireTrash(user);
        Order order = visible(id, user);
        order.softDelete(Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
        history.record(EntityType.ORDER, id, user.id(), "deleted", null);
    }

    public PageResponse<OrderSummaryDto> listDeleted(Pageable pageable, CurrentUser user) {
        requireTrash(user);
        return PageResponse.of(orders.findAll(OrderSpecs.deleted().and(OrderSpecs.visibleTo(user)), pageable),
                mapper::toSummary);
    }

    @Transactional
    public OrderDto restore(long id, CurrentUser user) {
        requireTrash(user);
        Order order = orders.findWithDetailsById(id)
                .filter(Order::isDeleted)
                .filter(o -> user.canSeeBranch(idOf(o.getBranch())))
                .orElseThrow(() -> new NotFoundException("Заказ #" + id + " в корзине не найден"));
        order.restore();
        history.record(EntityType.ORDER, id, user.id(), "restored", null);
        return mapper.toDto(order);
    }

    // ---------- Лента ----------

    @Override
    public EntityType entityType() {
        return EntityType.ORDER;
    }

    @Override
    public void checkVisible(long id, CurrentUser user) {
        visible(id, user);
    }

    // ---------- Внутреннее ----------

    /** Заказ, который пользователь имеет право видеть. Чужой филиал → 404, чтобы не раскрывать, что заказ есть. */
    private Order visible(long id, CurrentUser user) {
        if (!user.has(Section.ORDERS)) {
            throw new AccessDeniedException("Нет доступа к заказам");
        }
        return orders.findWithDetailsById(id)
                .filter(o -> !o.isDeleted())
                .filter(o -> user.canSeeBranch(idOf(o.getBranch())))
                .orElseThrow(() -> NotFoundException.of("Заказ", id));
    }

    private Branch branchForUser(Long branchId, CurrentUser user) {
        if (branchId == null) {
            return user.branchId() == null ? null : branches.get(user.branchId());
        }
        if (!user.allBranches() && !branchId.equals(user.branchId())) {
            throw new AccessDeniedException("Заказ можно создать только в своём филиале");
        }
        return branches.get(branchId);
    }

    private Client resolveClient(ClientRef ref, Branch branch) {
        if (ref.clientId() != null) {
            return clients.get(ref.clientId());
        }
        if (ref.phone() == null || ref.phone().isBlank()) {
            throw new BusinessException("client_required", "Укажите клиента или его телефон");
        }
        return clients.findOrCreate(ref.name(), ref.phone(), ref.email(), ref.city(), branch);
    }

    private List<OrderItem> buildItems(List<ItemRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException("empty_order", "В заказе нет позиций");
        }
        List<OrderItem> items = new ArrayList<>(requests.size());
        for (ItemRequest r : requests) {
            if (r.productId() != null) {
                Product p = products.get(r.productId());
                if (!p.isActive()) {
                    throw new BusinessException("product_inactive", "Товар «" + p.getName() + "» снят с продажи");
                }
                BigDecimal price = r.price() != null ? r.price() : p.getPrice();
                items.add(new OrderItem(p, p.getName(), price, r.quantity()));
            } else {
                if (r.name() == null || r.name().isBlank() || r.price() == null) {
                    throw new BusinessException("item_invalid", "Для позиции не из каталога нужны название и цена");
                }
                items.add(new OrderItem(null, r.name().trim(), r.price(), r.quantity()));
            }
        }
        return items;
    }

    private void requireTrash(CurrentUser user) {
        if (!user.has(Section.TRASH)) {
            throw new AccessDeniedException("Нет доступа к корзине");
        }
    }

    private static void checkVersion(Order order, Long expected) {
        if (expected != null && expected != order.getVersion()) {
            throw new ObjectOptimisticLockingFailureException(Order.class, order.getId());
        }
    }

    private static Long idOf(Branch b) {
        return b == null ? null : b.getId();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
