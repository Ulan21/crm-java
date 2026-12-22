package kz.signtech.crm.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public final class ProductDtos {

    private ProductDtos() {
    }

    /** externalId — GUID номенклатуры 1С; stock — остаток по складам Алматы (null — неизвестен). */
    public record ProductDto(Long id, String sku, String name, BigDecimal price, String unit, boolean active, long version,
            String externalId, String groupName, BigDecimal stock, Instant stockAt) {

        static ProductDto of(Product p) {
            return new ProductDto(p.getId(), p.getSku(), p.getName(), p.getPrice(), p.getUnit(), p.isActive(),
                    p.getVersion(), p.getExternalId(), p.getGroupName(), p.getStockQty(), p.getStockAt());
        }
    }

    public record ProductRequest(
            @NotBlank @Size(max = 64) String sku,
            @NotBlank @Size(max = 512) String name,
            @NotNull @DecimalMin("0.00") @Digits(integer = 16, fraction = 2) BigDecimal price,
            @Size(max = 16) String unit,
            Boolean active) {
    }
}
