package kz.signtech.integration.onec;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import kz.signtech.integration.IntegrationProperties;
import tools.jackson.databind.JsonNode;

/**
 * Остатки из 1С, как в боевой CRM: товарные регистры накопления в этой конфигурации через OData пусты,
 * реальный складской остаток — в бухрегистре «Типовой» на счёте 1330 (субконто: ExtDimension1 = номенклатура,
 * ExtDimension3 = склад, КоличествоBalance). Фильтровать по счёту OData не даёт, поэтому выгружаем весь
 * остаток (~3700 строк, ~7 с) и отбираем у себя. Берём только склады Алматы — у других филиалов свои базы.
 */
public class OneCStock {

    private static final String NOMENCLATURE = "Catalog_Номенклатура";

    private final ODataClient odata;
    private final IntegrationProperties.OneC config;

    public OneCStock(ODataClient odata, IntegrationProperties.OneC config) {
        this.odata = odata;
        this.config = config;
    }

    public record Snapshot(Map<String, BigDecimal> quantities, int rowsRead) {
    }

    public Snapshot load(LocalDate today) {
        Set<String> warehouses = new HashSet<>(config.warehouses());
        String entity = "AccountingRegister_Типовой/Balance(Period=datetime'" + today + "T23:59:59')";
        Map<String, BigDecimal> qty = new HashMap<>();
        int rows = 0;
        for (int skip = 0; ; skip += 1000) {
            var page = odata.page(entity, "$top=1000&$skip=" + skip);
            for (JsonNode r : page) {
                if (!config.stockAccount().equals(r.path("Account_Key").asString(null))
                        || !r.path("ExtDimension1_Type").asString("").endsWith(NOMENCLATURE)
                        || !warehouses.contains(r.path("ExtDimension3").asString(""))) {
                    continue;
                }
                String nomen = r.path("ExtDimension1").asString(null);
                BigDecimal q = OneCCatalog.decimal(r.path("КоличествоBalance"));
                if (nomen != null && q.signum() != 0) {
                    qty.merge(nomen, q, BigDecimal::add);
                }
            }
            rows += page.size();
            if (page.size() < 1000) {
                break;
            }
        }
        return new Snapshot(qty, rows);
    }
}
