package kz.signtech.crm.internal;

import io.swagger.v3.oas.annotations.Hidden;
import kz.signtech.crm.manager.ManagerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Данные менеджера для других сервисов (уведомления). Только нужные поля — не вся карточка. */
@Hidden
@RestController
@RequestMapping("/internal/managers")
public class InternalManagerController {

    private final ManagerService managers;

    public InternalManagerController(ManagerService managers) {
        this.managers = managers;
    }

    @GetMapping("/{id}")
    public ManagerContact contact(@PathVariable long id) {
        var m = managers.get(id);
        return new ManagerContact(m.getId(), m.getFullName(), m.getPhone(), m.isActive());
    }

    public record ManagerContact(Long id, String fullName, String phone, boolean active) {
    }
}
