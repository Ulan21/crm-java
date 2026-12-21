package kz.signtech.crm.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import kz.signtech.crm.common.persistence.BaseEntity;
import org.hibernate.envers.Audited;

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

    public void update(String name, BigDecimal price, String unit, boolean active) {
        this.name = name;
        this.price = price;
        if (unit != null && !unit.isBlank()) {
            this.unit = unit;
        }
        this.active = active;
    }
}
