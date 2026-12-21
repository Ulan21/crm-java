package kz.signtech.crm.client;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class ClientDtos {

    private ClientDtos() {
    }

    public record ClientDto(
            Long id,
            String fullName,
            String phone,
            String email,
            String city,
            Long branchId,
            String branchName,
            String note,
            Instant createdAt,
            long version) {
    }

    /** Карточка клиента: профиль + сводка по заказам. */
    public record ClientCardDto(ClientDto client, long ordersCount, BigDecimal doneTotal, Instant lastOrderAt) {
    }

    public record ClientRequest(
            @NotBlank @Size(max = 255) String fullName,
            @NotBlank String phone,
            @Email @Size(max = 128) String email,
            @Size(max = 128) String city,
            Long branchId,
            @Size(max = 4000) String note) {
    }
}
