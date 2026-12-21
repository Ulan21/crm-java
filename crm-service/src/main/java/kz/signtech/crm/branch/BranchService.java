package kz.signtech.crm.branch;

import java.util.List;
import java.util.Locale;
import kz.signtech.crm.common.error.ConflictException;
import kz.signtech.crm.common.error.NotFoundException;
import kz.signtech.crm.common.config.RedisConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BranchService {

    private final BranchRepository branches;
    private final BranchCacheVersion cacheVersion;

    public BranchService(BranchRepository branches, BranchCacheVersion cacheVersion) {
        this.branches = branches;
        this.cacheVersion = cacheVersion;
    }

    @Cacheable(cacheNames = RedisConfig.BRANCHES, key = "@branchCacheVersion.current()")
    public List<BranchDto> list() {
        return branches.findAllByOrderByNameAsc().stream().map(BranchDto::of).toList();
    }

    public Branch get(Long id) {
        return branches.findById(id).orElseThrow(() -> NotFoundException.of("Филиал", id));
    }

    public java.util.Optional<Branch> findByCode(String code) {
        return branches.findByCodeIgnoreCase(code);
    }

    @Transactional
    public BranchDto create(BranchRequest req) {
        String code = req.code().toUpperCase(Locale.ROOT);
        if (branches.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Филиал с кодом " + code + " уже есть");
        }
        BranchDto created = BranchDto.of(branches.save(new Branch(code, req.name(), req.city())));
        cacheVersion.bump();
        return created;
    }

    @Transactional
    public BranchDto update(Long id, BranchRequest req) {
        Branch branch = get(id);
        branch.rename(req.name(), req.city());
        if (req.active() != null) {
            branch.setActive(req.active());
        }
        cacheVersion.bump();
        return BranchDto.of(branch);
    }
}
