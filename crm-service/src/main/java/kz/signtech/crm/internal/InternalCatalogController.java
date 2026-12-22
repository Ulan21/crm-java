package kz.signtech.crm.internal;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import kz.signtech.crm.product.CatalogSync;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Приём каталога и остатков из integration-service (обмен с 1С). Только по X-Internal-Token. */
@Hidden
@RestController
@RequestMapping("/internal/catalog")
public class InternalCatalogController {

    private final CatalogSync sync;

    public InternalCatalogController(CatalogSync sync) {
        this.sync = sync;
    }

    @PutMapping("/products")
    public CatalogSync.Result products(@Valid @RequestBody CatalogSnapshot body) {
        return sync.applyCatalog(body.items().stream()
                .map(i -> new CatalogSync.Item(i.externalId(), i.sku(), i.name().strip(), i.group(), i.price()))
                .toList());
    }

    @PutMapping("/stock")
    public Map<String, Integer> stock(@Valid @RequestBody StockSnapshot body) {
        return Map.of("products", sync.applyStock(body.quantities(), body.at() == null ? Instant.now() : body.at()));
    }

    @PutMapping("/excluded")
    public Map<String, Integer> excluded(@Valid @RequestBody Excluded body) {
        return Map.of("changed", sync.setExcluded(body.externalIds(), body.excluded()));
    }

    public record Excluded(@NotNull List<String> externalIds, boolean excluded) {
    }

    public record CatalogSnapshot(@NotNull List<@Valid CatalogItem> items) {
    }

    public record CatalogItem(@NotBlank @Size(max = 36) String externalId, String sku,
            @NotBlank @Size(max = 512) String name, @Size(max = 255) String group,
            @NotNull @DecimalMin("0.01") BigDecimal price) {
    }

    public record StockSnapshot(Instant at, @NotNull Map<String, BigDecimal> quantities) {
    }
}
