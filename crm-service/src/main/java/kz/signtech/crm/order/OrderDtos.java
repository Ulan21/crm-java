package kz.signtech.crm.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import kz.signtech.crm.common.SalesChannel;

public final class OrderDtos {

    private OrderDtos() {
    }

    /** Строка в списке заказов. */
    public record OrderSummaryDto(
            Long id,
            String number,
            SalesChannel source,
            OrderStatus status,
            Long clientId,
            String clientName,
            String clientPhone,
            Long managerId,
            String managerName,
            Long branchId,
            String branchName,
            BigDecimal total,
            boolean paid,
            Instant createdAt) {
    }

    /** Карточка заказа. */
    public record OrderDto(
            Long id,
            String number,
            String externalId,
            SalesChannel source,
            OrderStatus status,
            Set<OrderStatus> allowedTransitions,
            Long clientId,
            String clientName,
            String clientPhone,
            Long managerId,
            String managerName,
            Long branchId,
            String branchName,
            DeliveryType deliveryType,
            String address,
            String customerComment,
            List<OrderItemDto> items,
            BigDecimal total,
            boolean paid,
            Instant createdAt,
            Instant updatedAt,
            long version) {
    }

    public record OrderItemDto(Long id, Long productId, String name, BigDecimal price, BigDecimal quantity,
            BigDecimal lineTotal) {
    }

    /**
     * Позиция: либо товар из каталога (productId, цену можно переопределить — скидка),
     * либо произвольная строка (name + price), например «Доставка».
     */
    public record ItemRequest(
            Long productId,
            @Size(max = 512) String name,
            @DecimalMin("0.00") @Digits(integer = 16, fraction = 2) BigDecimal price,
            @NotNull @DecimalMin(value = "0.001", message = "Количество должно быть больше нуля") BigDecimal quantity) {
    }

    /** Клиент заказа: существующий (clientId) или новый/найденный по телефону. */
    public record ClientRef(Long clientId, @Size(max = 255) String name, String phone, String email, String city) {
    }

    public record CreateOrderRequest(
            @NotNull @Valid ClientRef client,
            SalesChannel source,
            Long branchId,
            DeliveryType deliveryType,
            @Size(max = 2000) String address,
            @Size(max = 4000) String customerComment,
            @NotEmpty(message = "Добавьте хотя бы одну позицию") List<@Valid ItemRequest> items) {
    }

    public record UpdateOrderRequest(
            @NotNull DeliveryType deliveryType,
            @Size(max = 2000) String address,
            @Size(max = 4000) String customerComment,
            Long branchId,
            Long expectedVersion) {
    }

    public record ReplaceItemsRequest(
            @NotEmpty(message = "Добавьте хотя бы одну позицию") List<@Valid ItemRequest> items, Long expectedVersion) {
    }

    public record ChangeStatusRequest(@NotNull OrderStatus status, @Size(max = 500) String reason, Long expectedVersion) {
    }

    public record AssignRequest(Long managerId) {
    }

    public record PaidRequest(@NotNull Boolean paid) {
    }

    /** Фильтр списка (query-параметры). */
    public record OrderFilter(
            Set<OrderStatus> status,
            Long managerId,
            Boolean unassigned,
            Long branchId,
            Long clientId,
            Instant from,
            Instant to,
            String q) {
    }
}
