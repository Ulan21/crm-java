package kz.signtech.crm.order;

import java.util.List;
import kz.signtech.crm.order.OrderDtos.OrderDto;
import kz.signtech.crm.order.OrderDtos.OrderItemDto;
import kz.signtech.crm.order.OrderDtos.OrderSummaryDto;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface OrderMapper {

    @Mapping(target = "clientId", source = "client.id")
    @Mapping(target = "clientName", source = "client.fullName")
    @Mapping(target = "clientPhone", source = "client.phone")
    @Mapping(target = "managerId", source = "manager.id")
    @Mapping(target = "managerName", source = "manager.fullName")
    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    OrderSummaryDto toSummary(Order order);

    @Mapping(target = "clientId", source = "client.id")
    @Mapping(target = "clientName", source = "client.fullName")
    @Mapping(target = "clientPhone", source = "client.phone")
    @Mapping(target = "managerId", source = "manager.id")
    @Mapping(target = "managerName", source = "manager.fullName")
    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "branchName", source = "branch.name")
    @Mapping(target = "allowedTransitions", expression = "java(order.getStatus().allowedNext())")
    OrderDto toDto(Order order);

    List<OrderItemDto> toItemDtos(List<OrderItem> items);

    @Mapping(target = "productId", source = "product.id")
    @Mapping(target = "lineTotal", expression = "java(item.lineTotal())")
    OrderItemDto toItemDto(OrderItem item);
}
