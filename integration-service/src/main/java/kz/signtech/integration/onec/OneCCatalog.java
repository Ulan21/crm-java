package kz.signtech.integration.onec;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kz.signtech.integration.IntegrationProperties;
import tools.jackson.databind.JsonNode;

/**
 * Каталог из 1С так же, как прайс-лист боевой CRM:
 * <ul>
 *   <li>названия и группы — Catalog_Номенклатура (папки = разделы);</li>
 *   <li>цены — InformationRegister_ЦеныНоменклатуры. Регистр подчинён регистратору, срез последних через OData
 *       не работает (SliceLast → 400), поэтому читаем наборы записей и берём самую свежую цену нужного типа;</li>
 *   <li>позиция без цены в каталог не идёт.</li>
 * </ul>
 */
public class OneCCatalog {

    private static final String EMPTY_REF = "00000000-0000-0000-0000-000000000000";

    private final ODataClient odata;
    private final IntegrationProperties.OneC config;

    public OneCCatalog(ODataClient odata, IntegrationProperties.OneC config) {
        this.odata = odata;
        this.config = config;
    }

    public record Item(String externalId, String sku, String name, String group, BigDecimal price) {
    }

    public List<Item> load() {
        Map<String, Folder> folders = new HashMap<>();
        List<JsonNode> items = new ArrayList<>();
        for (JsonNode r : odata.all("Catalog_Номенклатура",
                "$select=Ref_Key,Description,Parent_Key,IsFolder,DeletionMark,Артикул", "Ref_Key", 1000, 20,
                n -> n.path("Ref_Key").asString(null))) {
            if (r.path("DeletionMark").asBoolean(false)) {
                continue;
            }
            if (r.path("IsFolder").asBoolean(false)) {
                folders.put(r.path("Ref_Key").asString(), new Folder(r.path("Description").asString("").strip(),
                        r.path("Parent_Key").asString(null)));
            } else {
                items.add(r);
            }
        }
        Map<String, BigDecimal> prices = latestPrices();
        List<Item> out = new ArrayList<>();
        for (JsonNode it : items) {
            String guid = it.path("Ref_Key").asString();
            BigDecimal price = prices.get(guid);
            if (price == null) {
                continue;
            }
            String name = it.path("Description").asString("").strip();
            if (name.isEmpty()) {
                continue;
            }
            out.add(new Item(guid, it.path("Артикул").asString("").strip(), name,
                    topGroup(folders, it.path("Parent_Key").asString(null)), price));
        }
        out.sort(Comparator.comparing((Item i) -> i.group().toLowerCase()).thenComparing(i -> i.name().toLowerCase()));
        return out;
    }

    /** {GUID номенклатуры: цена} — последняя по Period цена нужного типа (Розничная). */
    Map<String, BigDecimal> latestPrices() {
        Map<String, String> period = new HashMap<>();
        Map<String, BigDecimal> best = new HashMap<>();
        for (JsonNode doc : odata.all("InformationRegister_ЦеныНоменклатуры", "", "Recorder", 200, 15,
                n -> n.path("Recorder").asString(null))) {
            for (JsonNode r : doc.path("RecordSet")) {
                if (!config.priceType().equals(r.path("ТипЦен_Key").asString(null)) || !r.path("Active").asBoolean(true)) {
                    continue;
                }
                String key = r.path("Номенклатура_Key").asString(null);
                String per = r.path("Period").asString("");
                BigDecimal price = decimal(r.path("Цена"));
                if (key == null || price.signum() <= 0) {
                    continue;
                }
                if (!period.containsKey(key) || per.compareTo(period.get(key)) > 0) {
                    period.put(key, per);
                    best.put(key, price);
                }
            }
        }
        return best;
    }

    /** Поднимаемся до папки верхнего уровня — она и есть раздел каталога. */
    static String topGroup(Map<String, Folder> folders, String parent) {
        Set<String> seen = new HashSet<>();
        String cur = parent;
        String name = "";
        while (cur != null && folders.containsKey(cur) && seen.add(cur)) {
            Folder f = folders.get(cur);
            name = f.name();
            if (f.parent() == null || f.parent().equals(EMPTY_REF)) {
                break;
            }
            cur = f.parent();
        }
        return name.isEmpty() ? "Прочее" : name;
    }

    static BigDecimal decimal(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(n.isNumber() ? n.asString() : n.asString("0").replace(',', '.').replace(" ", ""));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    record Folder(String name, String parent) {
    }
}
