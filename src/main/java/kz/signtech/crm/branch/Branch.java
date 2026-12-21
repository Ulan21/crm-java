package kz.signtech.crm.branch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import kz.signtech.crm.common.persistence.BaseEntity;

/** Филиал компании. Менеджер видит заказы и заявки только своего филиала (если роль не «все филиалы»). */
@Entity
@Table(name = "branches")
public class Branch extends BaseEntity {

    @Column(nullable = false, unique = true, length = 16)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private boolean active = true;

    protected Branch() {
    }

    public Branch(String code, String name, String city) {
        this.code = code;
        this.name = name;
        this.city = city;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getCity() {
        return city;
    }

    public boolean isActive() {
        return active;
    }

    public void rename(String name, String city) {
        this.name = name;
        this.city = city;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
