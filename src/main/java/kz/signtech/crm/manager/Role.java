package kz.signtech.crm.manager;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import kz.signtech.crm.common.persistence.BaseEntity;
import kz.signtech.crm.security.Section;

/** Роль = набор разделов + признак «видит все филиалы». */
@Entity
@Table(name = "roles")
public class Role extends BaseEntity {

    public static final String ADMIN = "ADMIN";
    public static final String MANAGER = "MANAGER";

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "all_branches", nullable = false)
    private boolean allBranches;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "role_sections", joinColumns = @JoinColumn(name = "role_id"))
    @Column(name = "section", nullable = false)
    @Enumerated(EnumType.STRING)
    private Set<Section> sections = new HashSet<>();

    protected Role() {
    }

    public Role(String code, String name, boolean allBranches, Set<Section> sections) {
        this.code = code;
        this.name = name;
        this.allBranches = allBranches;
        this.sections = new HashSet<>(sections);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isAllBranches() {
        return allBranches;
    }

    public Set<Section> getSections() {
        return sections.isEmpty() ? EnumSet.noneOf(Section.class) : EnumSet.copyOf(sections);
    }

    public boolean isAdmin() {
        return ADMIN.equals(code);
    }
}
