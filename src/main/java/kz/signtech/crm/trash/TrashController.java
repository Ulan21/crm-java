package kz.signtech.crm.trash;

import io.swagger.v3.oas.annotations.tags.Tag;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.lead.LeadDtos.LeadDto;
import kz.signtech.crm.lead.LeadService;
import kz.signtech.crm.order.OrderDtos.OrderDto;
import kz.signtech.crm.order.OrderDtos.OrderSummaryDto;
import kz.signtech.crm.order.OrderService;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Корзина")
@RestController
@RequestMapping("/api/trash")
@PreAuthorize("hasAuthority('SECTION_TRASH')")
public class TrashController {

    private final OrderService orders;
    private final LeadService leads;

    public TrashController(OrderService orders, LeadService leads) {
        this.orders = orders;
        this.leads = leads;
    }

    @GetMapping("/orders")
    public PageResponse<OrderSummaryDto> orders(
            @PageableDefault(size = 30, sort = "deletedAt", direction = Sort.Direction.DESC) Pageable pageable,
            CurrentUser user) {
        return orders.listDeleted(pageable, user);
    }

    @PostMapping("/orders/{id}/restore")
    public OrderDto restoreOrder(@PathVariable long id, CurrentUser user) {
        return orders.restore(id, user);
    }

    @GetMapping("/leads")
    public PageResponse<LeadDto> leads(
            @PageableDefault(size = 30, sort = "deletedAt", direction = Sort.Direction.DESC) Pageable pageable,
            CurrentUser user) {
        return leads.listDeleted(pageable, user);
    }

    @PostMapping("/leads/{id}/restore")
    public LeadDto restoreLead(@PathVariable long id, CurrentUser user) {
        return leads.restore(id, user);
    }
}
