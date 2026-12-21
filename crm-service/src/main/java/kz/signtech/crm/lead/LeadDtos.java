package kz.signtech.crm.lead;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.order.DeliveryType;
import kz.signtech.crm.order.OrderDtos.ItemRequest;

public final class LeadDtos {

    private LeadDtos() {
    }

    public record LeadDto(
            Long id,
            String externalId,
            SalesChannel source,
            String formName,
            String name,
            String phone,
            String email,
            String productName,
            String message,
            LeadStatus status,
            Long managerId,
            String managerName,
            Long branchId,
            String branchName,
            Long clientId,
            Long orderId,
            Instant takenAt,
            Instant createdAt) {
    }

    public record CreateLeadRequest(
            SalesChannel source,
            @Size(max = 255) String name,
            @NotBlank String phone,
            @Email String email,
            @Size(max = 512) String productName,
            @Size(max = 4000) String message,
            Long branchId) {
    }

    public record ConvertLeadRequest(
            DeliveryType deliveryType,
            @Size(max = 2000) String address,
            @Size(max = 4000) String customerComment,
            @NotEmpty(message = "Добавьте хотя бы одну позицию") List<@Valid ItemRequest> items) {
    }

    public record RejectLeadRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record QueueInfo(long waiting) {
    }

    public record LeadFilter(Set<LeadStatus> status, Long managerId, Long branchId, Boolean mine, String q) {
    }
}
