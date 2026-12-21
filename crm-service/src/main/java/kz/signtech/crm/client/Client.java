package kz.signtech.crm.client;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.common.persistence.BaseEntity;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

/** Карточка клиента. Ключ — нормализованный телефон: один номер = один клиент. */
@Entity
@Audited
@Table(name = "clients")
public class Client extends BaseEntity {

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(nullable = false, unique = true, length = 16)
    private String phone;

    private String email;

    private String city;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    private String note;

    protected Client() {
    }

    public Client(String fullName, String phone) {
        this.fullName = fullName;
        this.phone = phone;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public String getEmail() {
        return email;
    }

    public String getCity() {
        return city;
    }

    public Branch getBranch() {
        return branch;
    }

    public String getNote() {
        return note;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public void setBranch(Branch branch) {
        this.branch = branch;
    }

    public void setNote(String note) {
        this.note = note;
    }

    /** Дозаполнение карточки из новой заявки/заказа: пустые поля заполняем, заполненные не трогаем. */
    public void fillBlanks(String fullName, String email, String city, Branch branch) {
        if (isBlank(this.fullName) || "Без имени".equals(this.fullName)) {
            if (!isBlank(fullName)) {
                this.fullName = fullName;
            }
        }
        if (isBlank(this.email) && !isBlank(email)) {
            this.email = email;
        }
        if (isBlank(this.city) && !isBlank(city)) {
            this.city = city;
        }
        if (this.branch == null && branch != null) {
            this.branch = branch;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
