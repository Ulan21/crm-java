package kz.signtech.crm.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public final class ProductDtos {

    private ProductDtos() {
    }

    public record ProductDto(Long id, String sku, String name, BigDecimal price, String unit, boolean active, long version) {

        static ProductDto of(Product p) {
            return new ProductDto(p.getId(), p.getSku(), p.getName(), p.getPrice(), p.getUnit(), p.isActive(),
                    p.getVersion());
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
