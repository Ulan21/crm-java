package kz.signtech.crm.order;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Set;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.order.OrderDtos.AssignRequest;
import kz.signtech.crm.order.OrderDtos.ChangeStatusRequest;
import kz.signtech.crm.order.OrderDtos.CreateOrderRequest;
import kz.signtech.crm.order.OrderDtos.OrderDto;
import kz.signtech.crm.order.OrderDtos.OrderFilter;
import kz.signtech.crm.order.OrderDtos.OrderSummaryDto;
import kz.signtech.crm.order.OrderDtos.PaidRequest;
import kz.signtech.crm.order.OrderDtos.ReplaceItemsRequest;
import kz.signtech.crm.order.OrderDtos.UpdateOrderRequest;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Заказы")
@RestController
@RequestMapping("/api/orders")
@PreAuthorize("hasAuthority('SECTION_ORDERS')")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<OrderSummaryDto> list(
            @RequestParam(required = false) Set<OrderStatus> status,
            @RequestParam(required = false) Long managerId,
            @RequestParam(required = false) Boolean unassigned,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long clientId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 30, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            CurrentUser user) {
        var filter = new OrderFilter(status, managerId, unassigned, branchId, clientId, from, to, q);
        return service.list(filter, pageable, user);
    }

    @GetMapping("/{id}")
    public OrderDto get(@PathVariable long id, CurrentUser user) {
        return service.get(id, user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto create(@Valid @RequestBody CreateOrderRequest req, CurrentUser user) {
        return service.create(req, user);
    }

    @PutMapping("/{id}")
    public OrderDto update(@PathVariable long id, @Valid @RequestBody UpdateOrderRequest req, CurrentUser user) {
        return service.update(id, req, user);
    }

    @PutMapping("/{id}/items")
    public OrderDto replaceItems(@PathVariable long id, @Valid @RequestBody ReplaceItemsRequest req,
            CurrentUser user) {
        return service.replaceItems(id, req.items(), req.expectedVersion(), user);
    }

    @PostMapping("/{id}/status")
    public OrderDto changeStatus(@PathVariable long id, @Valid @RequestBody ChangeStatusRequest req,
            CurrentUser user) {
        return service.changeStatus(id, req, user);
    }

    @PostMapping("/{id}/assign")
    public OrderDto assign(@PathVariable long id, @RequestBody AssignRequest req, CurrentUser user) {
        return service.assign(id, req.managerId(), user);
    }

    @PostMapping("/{id}/paid")
    public OrderDto setPaid(@PathVariable long id, @Valid @RequestBody PaidRequest req, CurrentUser user) {
        return service.setPaid(id, req.paid(), user);
    }

    /** Удаление = перенос в корзину (раздел TRASH). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, CurrentUser user) {
        service.delete(id, user);
    }
}
