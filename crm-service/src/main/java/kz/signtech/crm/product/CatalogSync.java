package kz.signtech.crm.product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Каталог из 1С. Выгрузка — полный снимок: что есть — создаём или обновляем, чего больше нет — снимаем
 * с продажи (не удаляем: на товар ссылаются старые заказы). Ручные товары CRM (без external_id) не трогаем.
 */
@Service
public class CatalogSync {

    private final ProductRepository products;

    public CatalogSync(ProductRepository products) {
        this.products = products;
    }

    public record Item(String externalId, String sku, String name, String group, BigDecimal price) {
    }

    public record Result(int created, int updated, int deactivated, int unchanged) {
    }

    @Transactional
    public Result applyCatalog(List<Item> items) {
        Map<String, Product> known = products.findByExternalIdIsNotNull().stream()
                .collect(Collectors.toMap(Product::getExternalId, Function.identity()));
        Set<String> takenSkus = new HashSet<>();
        products.findAll().forEach(p -> takenSkus.add(p.getSku().toLowerCase()));
        Set<String> seen = new HashSet<>();
        int created = 0;
        int updated = 0;
        int unchanged = 0;
        for (Item it : items) {
            if (!seen.add(it.externalId())) {
                continue;
            }
            Product p = known.get(it.externalId());
            if (p == null) {
                String sku = uniqueSku(it, takenSkus);
                products.save(Product.from1C(it.externalId(), sku, it.name(), it.price(), it.group()));
                created++;
            } else if (p.syncFrom1C(it.name(), it.price(), it.group())) {
                updated++;
            } else {
                unchanged++;
            }
        }
        int deactivated = 0;
        for (Product p : known.values()) {
            if (!seen.contains(p.getExternalId()) && p.deactivate()) {
                deactivated++;
            }
        }
        return new Result(created, updated, deactivated, unchanged);
    }

    /** Позиции, убранные менеджером из каталога (или возвращённые). Цену и название не трогаем. */
    @Transactional
    public int setExcluded(List<String> externalIds, boolean excluded) {
        int n = 0;
        for (String id : externalIds) {
            var p = products.findByExternalId(id).orElse(null);
            if (p != null && (excluded ? p.deactivate() : p.activate())) {
                n++;
            }
        }
        return n;
    }

    /** Остатки — тоже снимок: товара 1С нет в остатках — значит, его нет в наличии (0). */
    @Transactional
    public int applyStock(Map<String, BigDecimal> quantities, Instant at) {
        Map<String, BigDecimal> qty = new HashMap<>(quantities);
        int n = 0;
        for (Product p : products.findByExternalIdIsNotNull()) {
            p.stock(qty.getOrDefault(p.getExternalId(), BigDecimal.ZERO), at);
            n++;
        }
        return n;
    }

    /**
     * Артикул из 1С, если он есть и свободен. В 1С артикул бывает пустым или повторяется у разных
     * позиций, а в CRM он уникален — тогда берём начало GUID: «1C-35607e12» (или длиннее, если занято).
     */
    private static String uniqueSku(Item it, Set<String> taken) {
        String sku = it.sku() == null ? "" : it.sku().strip();
        if (sku.isEmpty() || sku.length() > 64 || taken.contains(sku.toLowerCase())) {
            // начала GUID у позиций, заведённых подряд, бывают одинаковыми — удлиняем, пока не станет уникальным
            String guid = it.externalId();
            for (int len : new int[] {8, 13, 18, guid.length()}) {
                sku = "1C-" + guid.substring(0, Math.min(len, guid.length()));
                if (!taken.contains(sku.toLowerCase())) {
                    break;
                }
            }
        }
        taken.add(sku.toLowerCase());
        return sku;
    }
}
