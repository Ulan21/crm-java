package kz.signtech.crm.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import kz.signtech.crm.common.persistence.BaseEntity;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;

/** Товар каталога. Цена здесь — текущая; в заказ она копируется, чтобы смена прайса не меняла старые заказы. */
@Entity
@Audited
@Table(name = "products")
public class Product extends BaseEntity {

    @Column(nullable = false, unique = true, length = 64)
    private String sku;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal price;

    @Column(nullable = false, length = 16)
    private String unit = "шт";

    @Column(nullable = false)
    private boolean active = true;

    /** Ref_Key номенклатуры в 1С. null — товар заведён вручную в CRM. */
    @Column(name = "external_id", unique = true, length = 36)
    private String externalId;

    /** Раздел верхнего уровня из 1С (папка номенклатуры). */
    @Column(name = "group_name")
    private String groupName;

    @NotAudited
    @Column(name = "stock_qty", precision = 18, scale = 3)
    private BigDecimal stockQty;

    @NotAudited
    @Column(name = "stock_at")
    private Instant stockAt;

    protected Product() {
    }

    public Product(String sku, String name, BigDecimal price, String unit) {
        this.sku = sku;
        this.name = name;
        this.price = price;
        if (unit != null && !unit.isBlank()) {
            this.unit = unit;
        }
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public String getUnit() {
        return unit;
    }

    public boolean isActive() {
        return active;
    }

    /** Новый товар из 1С. */
    public static Product from1C(String externalId, String sku, String name, BigDecimal price, String group) {
        Product p = new Product(sku, name, price, null);
        p.externalId = externalId;
        p.groupName = group;
        return p;
    }

    /**
     * Обновление из 1С. @return true — что-то поменялось (иначе не трогаем строку: без лишних версий в истории).
     */
    public boolean syncFrom1C(String name, BigDecimal price, String group) {
        boolean changed = !this.name.equals(name) || this.price.compareTo(price) != 0
                || !java.util.Objects.equals(this.groupName, group) || !this.active;
        if (changed) {
            this.name = name;
            this.price = price;
            this.groupName = group;
            this.active = true;
        }
        return changed;
    }

    /** Номенклатура пропала из выгрузки 1С (удалена или без цены) — снимаем с продажи, заказы не трогаем. */
    public boolean deactivate() {
        boolean was = active;
        active = false;
        return was;
    }

    public boolean activate() {
        boolean was = active;
        active = true;
        return !was;
    }

    public void stock(BigDecimal qty, Instant at) {
        this.stockQty = qty;
        this.stockAt = at;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getGroupName() {
        return groupName;
    }

    public BigDecimal getStockQty() {
        return stockQty;
    }

    public Instant getStockAt() {
        return stockAt;
    }

    public void update(String name, BigDecimal price, String unit, boolean active) {
        this.name = name;
        this.price = price;
        if (unit != null && !unit.isBlank()) {
            this.unit = unit;
        }
        this.active = active;
    }
}
