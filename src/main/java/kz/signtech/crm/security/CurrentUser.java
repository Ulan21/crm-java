package kz.signtech.crm.security;

import java.util.EnumSet;
import java.util.Set;

/**
 * Кто делает запрос. Собирается из JWT, в контроллер приходит параметром метода.
 *
 * @param branchId     филиал сотрудника (может быть null у ролей «все филиалы»)
 * @param allBranches  роль видит все филиалы
 */
public record CurrentUser(Long id, String login, String fullName, Long branchId, boolean allBranches, Set<Section> sections) {

    public CurrentUser {
        sections = sections.isEmpty() ? EnumSet.noneOf(Section.class) : EnumSet.copyOf(sections);
    }

    public boolean has(Section section) {
        return sections.contains(section);
    }

    /** Видит ли пользователь запись указанного филиала. Запись без филиала видят все. */
    public boolean canSeeBranch(Long recordBranchId) {
        return allBranches || recordBranchId == null || recordBranchId.equals(branchId);
    }
}
