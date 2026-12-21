package kz.signtech.crm.manager;

import java.util.List;
import kz.signtech.crm.branch.Branch;
import kz.signtech.crm.branch.BranchService;
import kz.signtech.crm.common.Phones;
import kz.signtech.crm.common.error.BusinessException;
import kz.signtech.crm.common.error.ConflictException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.manager.ManagerDtos.CreateManagerRequest;
import kz.signtech.crm.manager.ManagerDtos.ManagerDto;
import kz.signtech.crm.manager.ManagerDtos.RoleDto;
import kz.signtech.crm.manager.ManagerDtos.UpdateManagerRequest;
import kz.signtech.crm.security.CurrentUser;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ManagerService {

    private final ManagerRepository managers;
    private final RoleRepository roles;
    private final BranchService branches;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;

    public ManagerService(ManagerRepository managers, RoleRepository roles, BranchService branches,
            PasswordEncoder passwordEncoder, ApplicationEventPublisher events) {
        this.managers = managers;
        this.roles = roles;
        this.branches = branches;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
    }

    public List<ManagerDto> list() {
        return managers.findAllByOrderByFullNameAsc().stream().map(ManagerDto::of).toList();
    }

    public List<RoleDto> roles() {
        return roles.findAll().stream().map(RoleDto::of).toList();
    }

    public Manager get(Long id) {
        return managers.findById(id).orElseThrow(() -> NotFoundException.of("Менеджер", id));
    }

    @Transactional
    public ManagerDto create(CreateManagerRequest req) {
        if (managers.existsByLoginIgnoreCase(req.login())) {
            throw new ConflictException("Логин " + req.login() + " уже занят");
        }
        Role role = role(req.roleCode());
        Branch branch = branchFor(role, req.branchId());
        Manager m = new Manager(req.login().toLowerCase(), passwordEncoder.encode(req.password()),
                req.fullName().trim(), role, branch);
        m.setPhone(normalizePhone(req.phone()));
        return ManagerDto.of(managers.save(m));
    }

    @Transactional
    public ManagerDto update(Long id, UpdateManagerRequest req, CurrentUser actor) {
        Manager m = get(id);
        if (m.getId().equals(actor.id()) && (!req.active() || !req.roleCode().equals(m.getRole().getCode()))) {
            throw new BusinessException("self_lockout", "Нельзя отключить себя или сменить себе роль");
        }
        Role role = role(req.roleCode());
        m.updateProfile(req.fullName().trim(), normalizePhone(req.phone()), role, branchFor(role, req.branchId()));
        if (m.isActive() && !req.active()) {
            events.publishEvent(new CredentialsRevoked(m.getId()));
        }
        m.setActive(req.active());
        return ManagerDto.of(m);
    }

    @Transactional
    public void resetPassword(Long id, String password) {
        get(id).changePassword(passwordEncoder.encode(password));
        events.publishEvent(new CredentialsRevoked(id));
    }

    private Role role(String code) {
        return roles.findByCode(code).orElseThrow(() -> new NotFoundException("Роль " + code + " не найдена"));
    }

    /** Менеджеру без «всех филиалов» филиал обязателен — иначе он не увидит ни одного заказа. */
    private Branch branchFor(Role role, Long branchId) {
        if (branchId == null) {
            if (!role.isAllBranches()) {
                throw new BusinessException("branch_required", "Для роли «" + role.getName() + "» нужен филиал");
            }
            return null;
        }
        return branches.get(branchId);
    }

    private static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        return Phones.normalize(phone)
                .orElseThrow(() -> new BusinessException("bad_phone", "Некорректный номер телефона: " + phone));
    }
}
