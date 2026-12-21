package kz.signtech.crm.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.client.ClientService;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.manager.Manager;
import kz.signtech.crm.manager.ManagerService;
import kz.signtech.crm.manager.Role;
import kz.signtech.crm.product.ProductService;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.security.Section;
import kz.signtech.crm.timeline.EntityType;
import kz.signtech.crm.timeline.HistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

/** Правила назначения ответственного — без БД, на моках. */
@ExtendWith(MockitoExtension.class)
class OrderServiceAssignTest {

    @Mock OrderRepository orders;
    @Mock ClientService clients;
    @Mock BranchService branches;
    @Mock ProductService products;
    @Mock ManagerService managers;
    @Mock HistoryService history;
    @Mock ApplicationEventPublisher events;
    @Spy OrderMapper mapper = new OrderMapperImpl();
    @Spy Clock clock = Clock.systemUTC();

    @InjectMocks OrderService service;

    private final Branch almaty = branch(1L);
    private final Branch astana = branch(2L);
    private final Role managerRole = new Role(Role.MANAGER, "Менеджер", false, EnumSet.of(Section.ORDERS));
    private Order order;

    @BeforeEach
    void setUp() {
        order = new Order("ST-1", SalesChannel.SITE, new Client("Ерлан", "77771234567"), almaty);
        order.replaceItems(List.of(new OrderItem(null, "LED", BigDecimal.TEN, BigDecimal.ONE)));
        ReflectionTestUtils.setField(order, "id", 100L);
        when(orders.findWithDetailsById(100L)).thenReturn(Optional.of(order));
    }

    @Test
    void managerTakesFreeOrderToSelf() {
        Manager self = manager(10L, almaty);
        when(managers.get(10L)).thenReturn(self);

        var dto = service.assign(100L, 10L, user(10L, 1L, false));

        assertThat(dto.managerId()).isEqualTo(10L);
        verify(history).record(eq(EntityType.ORDER), eq(100L), eq(10L), eq("assigned"), any());
    }

    @Test
    void managerCannotAssignSomeoneElse() {
        assertThatThrownBy(() -> service.assign(100L, 11L, user(10L, 1L, false)))
                .isInstanceOf(AccessDeniedException.class);
        verify(managers, never()).get(anyLong());
    }

    @Test
    void managerCannotStealAssignedOrder() {
        order.assignTo(manager(11L, almaty));

        assertThatThrownBy(() -> service.assign(100L, 10L, user(10L, 1L, false)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void headCannotAssignManagerFromAnotherBranch() {
        when(managers.get(20L)).thenReturn(manager(20L, astana));

        assertThatThrownBy(() -> service.assign(100L, 20L, user(1L, null, true)))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("manager_wrong_branch");
    }

    @Test
    void orderOfAnotherBranchLooksMissing() {
        assertThatThrownBy(() -> service.assign(100L, 10L, user(10L, 2L, false)))
                .hasMessageContaining("Не найдено");
    }

    private Manager manager(long id, Branch branch) {
        Manager m = new Manager("m" + id, "hash", "Менеджер " + id, managerRole, branch);
        ReflectionTestUtils.setField(m, "id", id);
        return m;
    }

    private static Branch branch(long id) {
        Branch b = new Branch("B" + id, "Филиал " + id, "Город");
        ReflectionTestUtils.setField(b, "id", id);
        return b;
    }

    private static CurrentUser user(long id, Long branchId, boolean allBranches) {
        return new CurrentUser(id, "u" + id, "User", branchId, allBranches, EnumSet.of(Section.ORDERS));
    }
}
