package kz.signtech.crm.lead;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.client.Client;
import kz.signtech.crm.client.ClientService;
import kz.signtech.crm.common.Phones;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.common.web.PageResponse;
import kz.signtech.crm.lead.LeadDtos.ConvertLeadRequest;
import kz.signtech.crm.lead.LeadDtos.CreateLeadRequest;
import kz.signtech.crm.lead.LeadDtos.LeadDto;
import kz.signtech.crm.lead.LeadDtos.LeadFilter;
import kz.signtech.crm.manager.ManagerService;
import kz.signtech.crm.order.Order;
import kz.signtech.crm.order.OrderService;
import kz.signtech.crm.order.OrderService.NewOrder;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.security.Section;
import kz.signtech.crm.timeline.EntityType;
import kz.signtech.crm.timeline.HistoryService;
import kz.signtech.crm.timeline.TimelineTarget;
import kz.signtech.crm.events.LeadEvents.LeadCreated;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class LeadService implements TimelineTarget {

    private final LeadRepository leads;
    private final BranchService branches;
    private final ClientService clients;
    private final ManagerService managers;
    private final OrderService orders;
    private final HistoryService history;
    private final LeadMapper mapper;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public LeadService(LeadRepository leads, BranchService branches, ClientService clients, ManagerService managers,
            OrderService orders, HistoryService history, LeadMapper mapper, ApplicationEventPublisher events,
            Clock clock) {
        this.leads = leads;
        this.branches = branches;
        this.clients = clients;
        this.managers = managers;
        this.orders = orders;
        this.history = history;
        this.mapper = mapper;
        this.events = events;
        this.clock = clock;
    }

    public PageResponse<LeadDto> list(LeadFilter f, Pageable pageable, CurrentUser user) {
        Specification<Lead> spec = notDeleted().and(visibleTo(user));
        if (f.status() != null && !f.status().isEmpty()) {
            spec = spec.and((root, q, cb) -> root.get("status").in(f.status()));
        }
        Long managerId = Boolean.TRUE.equals(f.mine()) ? user.id() : f.managerId();
        if (managerId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("manager").get("id"), managerId));
        }
        if (f.branchId() != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("branch").get("id"), f.branchId()));
        }
        if (f.q() != null && !f.q().isBlank()) {
            String like = "%" + f.q().trim().toLowerCase(Locale.ROOT) + "%";
            var digits = Phones.searchDigits(f.q());
            spec = spec.and((root, q, cb) -> digits
                    .map(d -> cb.or(cb.like(cb.lower(root.get("name")), like), cb.like(root.get("phone"), "%" + d + "%")))
                    .orElseGet(() -> cb.like(cb.lower(root.get("name")), like)));
        }
        return PageResponse.of(leads.findAll(spec, pageable), mapper::toDto);
    }

    public LeadDto get(long id, CurrentUser user) {
        return mapper.toDto(visible(id, user));
    }

    public long queueSize(CurrentUser user) {
        requireLeads(user);
        return leads.queueSize(user.allBranches(), user.branchId());
    }

    @Transactional
    public LeadDto create(CreateLeadRequest req, CurrentUser user) {
        requireLeads(user);
        Branch branch = req.branchId() == null
                ? (user.branchId() == null ? null : branches.get(user.branchId()))
                : branches.get(req.branchId());
        if (branch != null && !user.canSeeBranch(branch.getId())) {
            throw new AccessDeniedException("Заявку можно создать только в своём филиале");
        }
        Lead lead = newLead(req.source() == null ? SalesChannel.PHONE : req.source(), req.name(), req.phone(),
                req.email(), branch, null, req.productName(), req.message());
        history.record(EntityType.LEAD, lead.getId(), user.id(), "created", null);
        return mapper.toDto(lead);
    }

    /** Заявка с сайта/приложения. Повторный вебхук с тем же externalId вернёт уже созданную. */
    @Transactional
    public IntegrationResult createFromIntegration(String externalId, SalesChannel source, String name, String phone,
            String email, String branchCode, String formName, String productName, String message) {
        Optional<Lead> existing = leads.findByExternalId(externalId);
        if (existing.isPresent()) {
            return new IntegrationResult(existing.get().getId(), false);
        }
        Branch branch = branchCode == null ? null : branches.findByCode(branchCode).orElse(null);
        Lead lead = newLead(source, name, phone, email, branch, formName, productName, message);
        lead.linkExternal(externalId);
        history.record(EntityType.LEAD, lead.getId(), null, "created", "Интеграция: " + source);
        return new IntegrationResult(lead.getId(), true);
    }

    public record IntegrationResult(Long id, boolean created) {
    }

    /** Взять следующую заявку из очереди своего филиала. Пусто — очередь пуста. */
    @Transactional
    public Optional<LeadDto> takeNext(CurrentUser user) {
        requireLeads(user);
        return leads.lockNextInQueue(user.allBranches(), user.branchId())
                .map(id -> {
                    Lead lead = leads.findWithDetailsById(id).orElseThrow();
                    lead.take(managers.get(user.id()), now());
                    history.record(EntityType.LEAD, id, user.id(), "taken", "Из очереди");
                    return mapper.toDto(lead);
                });
    }

    @Transactional
    public LeadDto take(long id, CurrentUser user) {
        Lead lead = visible(id, user);
        lead.take(managers.get(user.id()), now());
        history.record(EntityType.LEAD, id, user.id(), "taken", null);
        return mapper.toDto(lead);
    }

    @Transactional
    public LeadDto release(long id, CurrentUser user) {
        Lead lead = visibleOwnedOrHead(id, user);
        lead.release();
        history.record(EntityType.LEAD, id, user.id(), "released", "Возвращена в очередь");
        return mapper.toDto(lead);
    }

    @Transactional
    public LeadDto reject(long id, String reason, CurrentUser user) {
        Lead lead = visible(id, user);
        if (lead.getManager() != null && !lead.getManager().getId().equals(user.id()) && !user.allBranches()) {
            throw new AccessDeniedException("Заявка в работе у другого менеджера");
        }
        lead.reject();
        history.record(EntityType.LEAD, id, user.id(), "rejected", reason.trim());
        return mapper.toDto(lead);
    }

    /** Заявка → заказ. Клиент находится по телефону или создаётся; заказ получает источник заявки. */
    @Transactional
    public LeadDto convert(long id, ConvertLeadRequest req, CurrentUser user) {
        Lead lead = visibleOwnedOrHead(id, user);
        if (!user.has(Section.ORDERS)) {
            throw new AccessDeniedException("Нет доступа к заказам");
        }
        Client client = clients.findOrCreate(lead.getName(), lead.getPhone(), lead.getEmail(), null, lead.getBranch());
        Order order = orders.createInternal(new NewOrder(client, lead.getBranch(), lead.getSource(),
                req.deliveryType(), req.address(), req.customerComment(), req.items(), managers.get(user.id()), null),
                user.id());
        lead.convert(order);
        history.record(EntityType.LEAD, id, user.id(), "converted", "Заказ " + order.getNumber());
        return mapper.toDto(lead);
    }

    @Transactional
    public void delete(long id, CurrentUser user) {
        requireTrash(user);
        visible(id, user).softDelete(now());
        history.record(EntityType.LEAD, id, user.id(), "deleted", null);
    }

    public PageResponse<LeadDto> listDeleted(Pageable pageable, CurrentUser user) {
        requireTrash(user);
        Specification<Lead> deleted = (root, q, cb) -> cb.isNotNull(root.get("deletedAt"));
        Specification<Lead> spec = deleted.and(visibleTo(user));
        return PageResponse.of(leads.findAll(spec, pageable), mapper::toDto);
    }

    @Transactional
    public LeadDto restore(long id, CurrentUser user) {
        requireTrash(user);
        Lead lead = leads.findWithDetailsById(id)
                .filter(Lead::isDeleted)
                .filter(l -> user.canSeeBranch(l.getBranch() == null ? null : l.getBranch().getId()))
                .orElseThrow(() -> new NotFoundException("Заявка #" + id + " в корзине не найдена"));
        lead.restore();
        history.record(EntityType.LEAD, id, user.id(), "restored", null);
        return mapper.toDto(lead);
    }

    @Override
    public EntityType entityType() {
        return EntityType.LEAD;
    }

    @Override
    public void checkVisible(long id, CurrentUser user) {
        visible(id, user);
    }

    // ---------- Внутреннее ----------

    private Lead newLead(SalesChannel source, String name, String rawPhone, String email, Branch branch,
            String formName, String productName, String message) {
        String phone = Phones.normalize(rawPhone)
                .orElseThrow(() -> new BusinessException("bad_phone", "Некорректный номер телефона: " + rawPhone));
        Lead lead = new Lead(source, name == null ? null : name.trim(), phone, branch);
        lead.describe(formName, email, productName, message);
        leads.save(lead);
        events.publishEvent(new LeadCreated(lead.getId(), lead.getName(), phone, productName,
                branch == null ? null : branch.getId(), branch == null ? null : branch.getName(), source.name()));
        return lead;
    }

    private Lead visible(long id, CurrentUser user) {
        requireLeads(user);
        return leads.findWithDetailsById(id)
                .filter(l -> !l.isDeleted())
                .filter(l -> user.canSeeBranch(l.getBranch() == null ? null : l.getBranch().getId()))
                .orElseThrow(() -> NotFoundException.of("Заявка", id));
    }

    /** Действия над заявкой в работе: её менеджер или руководитель. */
    private Lead visibleOwnedOrHead(long id, CurrentUser user) {
        Lead lead = visible(id, user);
        boolean owner = lead.getManager() != null && lead.getManager().getId().equals(user.id());
        if (!owner && !user.allBranches()) {
            throw new AccessDeniedException("Заявка в работе у другого менеджера");
        }
        return lead;
    }

    private static Specification<Lead> notDeleted() {
        return (root, q, cb) -> cb.isNull(root.get("deletedAt"));
    }

    private static Specification<Lead> visibleTo(CurrentUser user) {
        if (user.allBranches()) {
            return Specification.unrestricted();
        }
        return (root, q, cb) -> cb.or(cb.isNull(root.get("branch")),
                cb.equal(root.get("branch").get("id"), user.branchId()));
    }

    private static void requireLeads(CurrentUser user) {
        if (!user.has(Section.LEADS)) {
            throw new AccessDeniedException("Нет доступа к заявкам");
        }
    }

    private static void requireTrash(CurrentUser user) {
        if (!user.has(Section.TRASH)) {
            throw new AccessDeniedException("Нет доступа к корзине");
        }
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
