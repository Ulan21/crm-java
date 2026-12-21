package kz.signtech.crm.lead;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Set;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.lead.LeadDtos.ConvertLeadRequest;
import kz.signtech.crm.lead.LeadDtos.CreateLeadRequest;
import kz.signtech.crm.lead.LeadDtos.LeadDto;
import kz.signtech.crm.lead.LeadDtos.LeadFilter;
import kz.signtech.crm.lead.LeadDtos.QueueInfo;
import kz.signtech.crm.lead.LeadDtos.RejectLeadRequest;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Заявки")
@RestController
@RequestMapping("/api/leads")
@PreAuthorize("hasAuthority('SECTION_LEADS')")
public class LeadController {

    private final LeadService service;

    public LeadController(LeadService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<LeadDto> list(
            @RequestParam(required = false) Set<LeadStatus> status,
            @RequestParam(required = false) Long managerId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 30, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            CurrentUser user) {
        return service.list(new LeadFilter(status, managerId, branchId, mine, q), pageable, user);
    }

    @GetMapping("/{id}")
    public LeadDto get(@PathVariable long id, CurrentUser user) {
        return service.get(id, user);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LeadDto create(@Valid @RequestBody CreateLeadRequest req, CurrentUser user) {
        return service.create(req, user);
    }

    @GetMapping("/queue")
    public QueueInfo queue(CurrentUser user) {
        return new QueueInfo(service.queueSize(user));
    }

    /** Взять следующую заявку. 204 — очередь пуста. */
    @PostMapping("/queue/next")
    public ResponseEntity<LeadDto> takeNext(CurrentUser user) {
        return service.takeNext(user).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/take")
    public LeadDto take(@PathVariable long id, CurrentUser user) {
        return service.take(id, user);
    }

    @PostMapping("/{id}/release")
    public LeadDto release(@PathVariable long id, CurrentUser user) {
        return service.release(id, user);
    }

    @PostMapping("/{id}/reject")
    public LeadDto reject(@PathVariable long id, @Valid @RequestBody RejectLeadRequest req, CurrentUser user) {
        return service.reject(id, req.reason(), user);
    }

    @PostMapping("/{id}/convert")
    public LeadDto convert(@PathVariable long id, @Valid @RequestBody ConvertLeadRequest req, CurrentUser user) {
        return service.convert(id, req, user);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id, CurrentUser user) {
        service.delete(id, user);
    }
}
