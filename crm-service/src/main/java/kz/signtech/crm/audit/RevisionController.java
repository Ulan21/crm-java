package kz.signtech.crm.audit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import kz.signtech.crm.audit.OrderRevisions.OrderRevisionDto;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Заказы")
@RestController
public class RevisionController {

    private final OrderRevisions orderRevisions;

    public RevisionController(OrderRevisions orderRevisions) {
        this.orderRevisions = orderRevisions;
    }

    @Operation(summary = "Все версии заказа: снимок на каждой ревизии, автор и изменения")
    @GetMapping("/api/orders/{id}/revisions")
    @PreAuthorize("hasAuthority('SECTION_ORDERS')")
    public List<OrderRevisionDto> orderRevisions(@PathVariable long id, CurrentUser user) {
        return orderRevisions.of(id, user);
    }
}
