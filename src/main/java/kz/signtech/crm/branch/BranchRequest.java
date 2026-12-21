package kz.signtech.crm.branch;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BranchRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z]{2,16}", message = "Код — латиница, 2–16 букв") String code,
        @NotBlank @Size(max = 128) String name,
        @NotBlank @Size(max = 128) String city,
        Boolean active) {
}
