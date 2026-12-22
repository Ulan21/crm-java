package kz.signtech.chat.security;

import org.springframework.security.oauth2.jwt.Jwt;

/** Менеджер из JWT, выданного CRM: id, имя и филиал берём из claims — в CRM не ходим. */
public record CurrentUser(long id, String name, Long branchId, boolean allBranches) {

    public static CurrentUser from(Jwt jwt) {
        Object branch = jwt.getClaims().get("branch");
        Boolean all = jwt.getClaimAsBoolean("all_branches");
        String name = jwt.getClaimAsString("name");
        return new CurrentUser(Long.parseLong(jwt.getSubject()), name == null ? "Менеджер" : name,
                branch instanceof Number n ? n.longValue() : null, Boolean.TRUE.equals(all));
    }

    public boolean canSeeBranch(Long recordBranch) {
        return allBranches || recordBranch == null || recordBranch.equals(branchId);
    }

    /** Руководитель (видит все филиалы) может вмешаться в чужой диалог. */
    public boolean isHead() {
        return allBranches;
    }
}
