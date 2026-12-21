package kz.signtech.crm.branch;

public record BranchDto(Long id, String code, String name, String city, boolean active) {

    public static BranchDto of(Branch b) {
        return new BranchDto(b.getId(), b.getCode(), b.getName(), b.getCity(), b.isActive());
    }
}
