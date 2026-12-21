package kz.signtech.crm.manager;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import kz.signtech.crm.manager.ManagerDtos.CreateManagerRequest;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;
import kz.signtech.crm.manager.ManagerDtos.ResetPasswordRequest;
import kz.signtech.crm.manager.ManagerDtos.RoleDto;
import kz.signtech.crm.manager.ManagerDtos.UpdateManagerRequest;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Менеджеры")
@RestController
@RequestMapping("/api/managers")
@PreAuthorize("hasAuthority('SECTION_MANAGERS')")
public class ManagerController {

    private final ManagerService service;

    public ManagerController(ManagerService service) {
        this.service = service;
    }

    @GetMapping
    public List<ManagerDto> list() {
        return service.list();
    }

    @GetMapping("/roles")
    public List<RoleDto> roles() {
        return service.roles();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ManagerDto create(@Valid @RequestBody CreateManagerRequest req) {
        return service.create(req);
    }

    @PutMapping("/{id}")
    public ManagerDto update(@PathVariable Long id, @Valid @RequestBody UpdateManagerRequest req, CurrentUser actor) {
        return service.update(id, req, actor);
    }

    @PostMapping("/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@PathVariable Long id, @Valid @RequestBody ResetPasswordRequest req) {
        service.resetPassword(id, req.password());
    }
}
