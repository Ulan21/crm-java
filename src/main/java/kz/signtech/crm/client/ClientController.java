package kz.signtech.crm.client;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kz.signtech.crm.client.ClientDtos.ClientCardDto;
import kz.signtech.crm.client.ClientDtos.ClientDto;
import kz.signtech.crm.client.ClientDtos.ClientRequest;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Клиенты")
@RestController
@RequestMapping("/api/clients")
@PreAuthorize("hasAuthority('SECTION_CLIENTS')")
public class ClientController {

    private final ClientService service;

    public ClientController(ClientService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<ClientDto> search(
            @RequestParam(required = false) String q,
            @PageableDefault(size = 30, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.search(q, pageable);
    }

    @GetMapping("/{id}")
    public ClientCardDto card(@PathVariable long id) {
        return service.card(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClientDto create(@Valid @RequestBody ClientRequest req, CurrentUser user) {
        return service.create(req, user);
    }

    @PutMapping("/{id}")
    public ClientDto update(@PathVariable long id, @Valid @RequestBody ClientRequest req, CurrentUser user) {
        return service.update(id, req, user);
    }
}
