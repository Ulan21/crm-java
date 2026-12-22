package kz.signtech.integration.onec;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kz.signtech.integration.crm.CrmClient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Убрать из каталога» / «вернуть». Сохраняем у себя и сразу сообщаем CRM — 1С при этом не трогаем:
 * в боевой CRM исключение тоже действует мгновенно, без новой выгрузки.
 */
@Service
public class CatalogExclusions {

    private final JdbcTemplate jdbc;
    private final CrmClient crm;

    public CatalogExclusions(JdbcTemplate jdbc, CrmClient crm) {
        this.jdbc = jdbc;
        this.crm = crm;
    }

    public Set<String> all() {
        return new HashSet<>(jdbc.queryForList("SELECT guid FROM catalog_excluded", String.class));
    }

    @Transactional
    public int set(List<String> guids, boolean excluded, Long managerId) {
        List<String> clean = guids.stream().filter(g -> g != null && g.length() == 36).map(String::toLowerCase)
                .distinct().limit(2000).toList();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Не переданы товары");
        }
        for (String g : clean) {
            if (excluded) {
                jdbc.update("INSERT INTO catalog_excluded (guid, manager_id) VALUES (?, ?) ON CONFLICT (guid) "
                        + "DO UPDATE SET manager_id = EXCLUDED.manager_id", g, managerId);
            } else {
                jdbc.update("DELETE FROM catalog_excluded WHERE guid = ?", g);
            }
        }
        crm.putExcluded(clean, excluded);
        return clean.size();
    }
}
