package kz.signtech.crm.client;

import java.util.Locale;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.client.ClientDtos.ClientCardDto;
import kz.signtech.crm.client.ClientDtos.ClientDto;
import kz.signtech.crm.client.ClientDtos.ClientRequest;
import kz.signtech.crm.common.Phones;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.error.ConflictException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.security.Section;
import kz.signtech.crm.timeline.EntityType;
import kz.signtech.crm.timeline.HistoryService;
import kz.signtech.crm.timeline.TimelineTarget;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** База клиентов общая для всех филиалов (клиент из Шымкента может купить в Алматы). */
@Service
@Transactional(readOnly = true)
public class ClientService implements TimelineTarget {

    private final ClientRepository clients;
    private final BranchService branches;
    private final ClientMapper mapper;
    private final ClientStats stats;
    private final HistoryService history;

    public ClientService(ClientRepository clients, BranchService branches, ClientMapper mapper, ClientStats stats,
            HistoryService history) {
        this.clients = clients;
        this.branches = branches;
        this.mapper = mapper;
        this.stats = stats;
        this.history = history;
    }

    public PageResponse<ClientDto> search(String q, Pageable pageable) {
        return PageResponse.of(clients.findAll(matches(q), pageable), mapper::toDto);
    }

    public ClientCardDto card(long id) {
        Client c = get(id);
        ClientStats.Summary s = stats.summary(id);
        return new ClientCardDto(mapper.toDto(c), s.ordersCount(), s.doneTotal(), s.lastOrderAt());
    }

    public Client get(long id) {
        return clients.findById(id).orElseThrow(() -> NotFoundException.of("Клиент", id));
    }

    @Transactional
    public ClientDto create(ClientRequest req, CurrentUser user) {
        String phone = requirePhone(req.phone());
        if (clients.existsByPhone(phone)) {
            throw new ConflictException("Клиент с номером " + phone + " уже есть");
        }
        Client c = new Client(req.fullName().trim(), phone);
        apply(c, req);
        clients.save(c);
        history.record(EntityType.CLIENT, c.getId(), user.id(), "created", null);
        return mapper.toDto(c);
    }

    @Transactional
    public ClientDto update(long id, ClientRequest req, CurrentUser user) {
        Client c = get(id);
        String phone = requirePhone(req.phone());
        if (!phone.equals(c.getPhone())) {
            throw new BusinessException("phone_immutable", "Телефон — ключ клиента, его нельзя сменить. Создайте новую карточку");
        }
        c.setFullName(req.fullName().trim());
        apply(c, req);
        history.record(EntityType.CLIENT, id, user.id(), "updated", null);
        return mapper.toDto(c);
    }

    /**
     * Найти клиента по телефону или завести нового. Используют заказы, заявки и вебхуки сайта.
     * Если клиент уже есть, дозаполняем пустые поля карточки.
     */
    @Transactional
    public Client findOrCreate(String name, String rawPhone, String email, String city, Branch branch) {
        String phone = requirePhone(rawPhone);
        String safeName = name == null || name.isBlank() ? "Без имени" : name.trim();
        return clients.findByPhone(phone)
                .map(existing -> {
                    existing.fillBlanks(safeName, email, city, branch);
                    return existing;
                })
                .orElseGet(() -> {
                    Client c = new Client(safeName, phone);
                    c.fillBlanks(null, email, city, branch);
                    return clients.save(c);
                });
    }

    @Override
    public EntityType entityType() {
        return EntityType.CLIENT;
    }

    @Override
    public void checkVisible(long id, CurrentUser user) {
        if (!user.has(Section.CLIENTS)) {
            throw new AccessDeniedException("Нет доступа к клиентам");
        }
        if (!clients.existsById(id)) {
            throw NotFoundException.of("Клиент", id);
        }
    }

    private void apply(Client c, ClientRequest req) {
        c.setEmail(blankToNull(req.email()));
        c.setCity(blankToNull(req.city()));
        c.setNote(blankToNull(req.note()));
        c.setBranch(req.branchId() == null ? null : branches.get(req.branchId()));
    }

    private static String requirePhone(String raw) {
        return Phones.normalize(raw)
                .orElseThrow(() -> new BusinessException("bad_phone", "Некорректный номер телефона: " + raw));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Поиск по имени, телефону (любой формат) или email. */
    private static Specification<Client> matches(String q) {
        if (q == null || q.isBlank()) {
            return Specification.unrestricted();
        }
        String text = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        var digits = Phones.searchDigits(q);
        return (root, query, cb) -> {
            var byName = cb.like(cb.lower(root.get("fullName")), text);
            var byEmail = cb.like(cb.lower(root.get("email")), text);
            return digits.map(d -> cb.or(byName, byEmail, cb.like(root.get("phone"), "%" + d + "%")))
                    .orElseGet(() -> cb.or(byName, byEmail));
        };
    }
}
