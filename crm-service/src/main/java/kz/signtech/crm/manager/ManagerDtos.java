package kz.signtech.crm.manager;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Set;
import kz.signtech.crm.security.Section;

public final class ManagerDtos {

    private ManagerDtos() {
    }

    public record ManagerDto(
            Long id,
            String login,
            String fullName,
            String phone,
            Long branchId,
            String branchName,
            String roleCode,
            String roleName,
            Set<Section> sections,
            boolean active,
            Instant lastSeenAt) {

        public static ManagerDto of(Manager m) {
            return new ManagerDto(
                    m.getId(),
                    m.getLogin(),
                    m.getFullName(),
                    m.getPhone(),
                    m.getBranch() == null ? null : m.getBranch().getId(),
                    m.getBranch() == null ? null : m.getBranch().getName(),
                    m.getRole().getCode(),
                    m.getRole().getName(),
                    m.getRole().getSections(),
                    m.isActive(),
                    m.getLastSeenAt());
        }
    }

    public record CreateManagerRequest(
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9._-]{3,64}", message = "Логин — латиница, цифры, . _ -, от 3 символов")
                    String login,
            @NotBlank @Size(min = 8, max = 128, message = "Пароль — от 8 символов") String password,
            @NotBlank @Size(max = 128) String fullName,
            String phone,
            Long branchId,
            @NotBlank String roleCode) {
    }

    public record UpdateManagerRequest(
            @NotBlank @Size(max = 128) String fullName,
            String phone,
            Long branchId,
            @NotBlank String roleCode,
            @NotNull Boolean active) {
    }

    public record ResetPasswordRequest(@NotBlank @Size(min = 8, max = 128) String password) {
    }

    public record RoleDto(String code, String name, boolean allBranches, Set<Section> sections) {

        public static RoleDto of(Role r) {
            return new RoleDto(r.getCode(), r.getName(), r.isAllBranches(), r.getSections());
        }
    }
}
