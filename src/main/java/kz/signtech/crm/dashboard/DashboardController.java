package kz.signtech.crm.dashboard;

import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import kz.signtech.crm.dashboard.DashboardDtos.Dashboard;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Сводка")
@RestController
@RequestMapping("/api/dashboard")
@PreAuthorize("hasAuthority('SECTION_DASHBOARD')")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping
    public Dashboard get(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long branchId,
            CurrentUser user) {
        return service.build(from, to, branchId, user);
    }
}
