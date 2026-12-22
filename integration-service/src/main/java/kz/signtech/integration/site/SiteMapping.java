package kz.signtech.integration.site;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import kz.signtech.integration.site.BitrixDb.BasketItem;
import kz.signtech.integration.site.BitrixDb.Order;
import kz.signtech.integration.site.BitrixDb.User;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Заказ и заявка Битрикса → формат вебхука CRM. Правила — из боевой синхронизации. */
public final class SiteMapping {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private SiteMapping() {
    }

    /**
     * Контакты: сначала свойства заказа; чего нет — из профиля покупателя.
     * Телефон иногда только в логине («+7701…» — вход по номеру).
     */
    static Contacts contacts(Map<String, String> props, User user) {
        String name = props.getOrDefault("FIO", "");
        String phone = props.getOrDefault("PHONE", "");
        String email = props.getOrDefault("EMAIL", "");
        String city = !props.getOrDefault("CITY", "").isEmpty() ? props.get("CITY") : props.getOrDefault("LOCATION", "");
        String address = props.getOrDefault("ADDRESS", "");
        if (user != null) {
            if (name.isEmpty()) {
                name = (blank(user.name()) + " " + blank(user.lastName())).strip();
            }
            if (email.isEmpty()) {
                email = blank(user.email());
            }
            if (phone.isEmpty()) {
                phone = blank(user.personalPhone());
            }
            if (phone.isEmpty() && blank(user.login()).startsWith("+")) {
                phone = user.login();
            }
            if (city.isEmpty()) {
                city = blank(user.city());
            }
        }
        return new Contacts(name, phone, email, city, address);
    }

    record Contacts(String name, String phone, String email, String city, String address) {
    }

    /** Заказ мобильного приложения: маркер XML_ID или шаблон COMMENTS («Имя: …»). */
    static boolean isMobile(Order o) {
        return "mobile_app".equals(o.xmlId()) || blank(o.comments()).startsWith("Имя:");
    }

    /**
     * COMMENTS мобильного заказа: строки «Имя/Телефон/Email/Адрес/Доставка/Оплата/Комментарий»
     * и машинная строка «#META {json}» со способами доставки и оплаты.
     */
    static Map<String, Object> parseMobileComments(String comments) {
        Map<String, String> keys = Map.of("Имя", "name", "Телефон", "phone", "Email", "email", "Адрес", "address",
                "Доставка", "delivery", "Оплата", "payment", "Комментарий", "comment");
        Map<String, Object> out = new HashMap<>();
        for (String line : blank(comments).split("\\R")) {
            if (line.startsWith("#META")) {
                try {
                    out.put("meta", JSON.readTree(line.substring(5).strip()));
                } catch (RuntimeException ignored) {
                    // битая служебная строка — не повод терять заказ
                }
                continue;
            }
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = keys.get(line.substring(0, colon).strip());
            String value = line.substring(colon + 1).strip();
            if (key != null && !value.isEmpty()) {
                out.put(key, value);
            }
        }
        return out;
    }

    /**
     * Служба доставки сайта → способ доставки CRM. Службы signtech.kz: «Самовывоз», «Без доставки»,
     * «Грузовой» (транспортной компанией) и курьерские — «Доставка курьером», «Курьерская доставка», «Курьер»,
     * «Яндекс Доставка», «Экспресс». Само название всё равно уходит в комментарий заказа.
     */
    static String deliveryType(String name) {
        String n = blank(name).toLowerCase(Locale.ROOT);
        if (n.isEmpty() || n.equals("без доставки")) {
            return null;
        }
        if (n.contains("самовывоз")) {
            return "PICKUP";
        }
        if (n.contains("грузов")) {
            return "TRANSPORT_COMPANY";
        }
        return "COURIER";
    }

    /** GUID номенклатуры из XML_ID товара (у торгового предложения — часть до «#»). */
    static String guid(String xmlId) {
        String x = blank(xmlId);
        int hash = x.indexOf('#');
        String g = hash >= 0 ? x.substring(0, hash) : x;
        return g.matches("[0-9a-fA-F-]{36}") ? g.toLowerCase(Locale.ROOT) : null;
    }

    static Map<String, Object> order(Order o, Map<String, String> props, User user, String paySystem,
            String delivery, List<BasketItem> items, String branchCode) {
        Contacts c = contacts(props, user);
        String name = c.name();
        String phone = c.phone();
        String email = c.email();
        String address = c.address();
        String comment = blank(o.userDescription());
        String source = "SITE";
        if (isMobile(o)) {
            source = "MOBILE_APP";
            Map<String, Object> mc = parseMobileComments(o.comments());
            JsonNode meta = (JsonNode) mc.get("meta");
            name = name.isEmpty() ? (String) mc.getOrDefault("name", "") : name;
            phone = phone.isEmpty() ? (String) mc.getOrDefault("phone", "") : phone;
            address = address.isEmpty() ? (String) mc.getOrDefault("address", "") : address;
            comment = comment.isEmpty() ? (String) mc.getOrDefault("comment", "") : comment;
            // настоящий email клиента из заказа; гостевой mobile.guest@… — не его
            String mobEmail = (String) mc.getOrDefault("email", meta == null ? null : meta.path("email").asString(null));
            if (mobEmail != null) {
                email = mobEmail;
            } else if (email.startsWith("mobile.guest@")) {
                email = "";
            }
            // у мобильных заказов способы доставки/оплаты в Битриксе пустые — они в COMMENTS/META
            delivery = (String) mc.getOrDefault("delivery", meta == null ? delivery : meta.path("dl").asString(delivery));
            paySystem = (String) mc.getOrDefault("payment", meta == null ? paySystem : meta.path("pl").asString(paySystem));
        }
        StringBuilder note = new StringBuilder("Заказ №").append(o.accountNumber()).append(" с сайта");
        if (paySystem != null && !paySystem.isBlank()) {
            note.append("\nОплата: ").append(paySystem);
        }
        if (delivery != null && !delivery.isBlank()) {
            note.append("\nДоставка: ").append(delivery);
        }
        if (o.payed()) {
            note.append("\nОплачен на сайте");
        }
        if (!comment.isBlank()) {
            note.append("\nКомментарий клиента: ").append(comment);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("externalId", "bitrix-" + o.id());
        out.put("source", source);
        out.put("customerName", name);
        out.put("phone", phone);
        out.put("email", email.isBlank() ? null : email);
        out.put("city", c.city().isBlank() ? null : c.city());
        out.put("branchCode", branchCode);
        out.put("deliveryType", deliveryType(delivery));
        out.put("address", address.isBlank() ? null : address);
        out.put("comment", note.toString());
        out.put("items", items.stream().map(i -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("externalId", guid(i.productXmlId()));
            m.put("name", i.name());
            m.put("price", i.price());
            m.put("quantity", i.quantity());
            return m;
        }).toList());
        return out;
    }

    static Map<String, Object> lead(BitrixDb.FormResult r, Map<String, String> data) {
        String name = data.getOrDefault("CLIENT_NAME", data.getOrDefault("NAME", data.getOrDefault("FIO", "")));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("externalId", "form-" + r.id());
        out.put("source", "SITE");
        out.put("name", name.isBlank() ? null : name);
        out.put("phone", data.getOrDefault("PHONE", ""));
        out.put("email", data.get("EMAIL"));
        out.put("formName", r.formName());
        out.put("productName", data.get("PRODUCT_NAME"));
        out.put("message", data.get("MESSAGE"));
        return out;
    }

    private static String blank(String s) {
        return s == null ? "" : s.strip();
    }
}
