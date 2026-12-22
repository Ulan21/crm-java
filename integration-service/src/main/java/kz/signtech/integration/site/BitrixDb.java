package kz.signtech.integration.site;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Чтение базы сайта на Битриксе (sitemanager). Только SELECT: у пользователя БД нет прав на запись,
 * сайт ничего не знает о CRM. Таблицы и поля — штатные модулей sale и form.
 */
public class BitrixDb implements AutoCloseable {

    private final JdbcTemplate jdbc;
    private final AutoCloseable pool;

    public BitrixDb(JdbcTemplate jdbc, AutoCloseable pool) {
        this.jdbc = jdbc;
        this.pool = pool;
    }

    @Override
    public void close() throws Exception {
        if (pool != null) {
            pool.close();
        }
    }

    public record Order(long id, String lid, String accountNumber, BigDecimal price, String currency, boolean payed,
            boolean canceled, String statusId, Long userId, String userDescription, String comments, String xmlId) {
    }

    public record User(String name, String lastName, String email, String personalPhone, String login, String city) {
    }

    public record BasketItem(long productId, String name, BigDecimal price, BigDecimal quantity, String productXmlId) {
    }

    public record FormResult(long id, long formId, String formName) {
    }

    public Optional<Order> order(long id) {
        return jdbc.query("""
                SELECT ID, LID, ACCOUNT_NUMBER, PRICE, CURRENCY, PAYED, CANCELED, STATUS_ID, USER_ID,
                       USER_DESCRIPTION, COMMENTS, XML_ID
                FROM b_sale_order WHERE ID = ?""", (rs, i) -> new Order(rs.getLong(1), rs.getString(2),
                rs.getString(3), rs.getBigDecimal(4), rs.getString(5), "Y".equals(rs.getString(6)),
                "Y".equals(rs.getString(7)), rs.getString(8), (Long) rs.getObject(9, Long.class), rs.getString(10),
                rs.getString(11), rs.getString(12)), id).stream().findFirst();
    }

    /** Свойства заказа (FIO, PHONE, EMAIL, CITY, LOCATION, ADDRESS) по коду. */
    public Map<String, String> orderProps(long orderId) {
        Map<String, String> out = new HashMap<>();
        jdbc.query("SELECT CODE, VALUE FROM b_sale_order_props_value WHERE ORDER_ID = ?", rs -> {
            if (rs.getString(1) != null) {
                out.put(rs.getString(1), rs.getString(2) == null ? "" : rs.getString(2).strip());
            }
        }, orderId);
        return out;
    }

    public Optional<User> user(long id) {
        return jdbc.query("SELECT NAME, LAST_NAME, EMAIL, PERSONAL_PHONE, LOGIN, PERSONAL_CITY FROM b_user WHERE ID = ?",
                (rs, i) -> new User(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6)), id).stream().findFirst();
    }

    public Optional<String> paySystem(long orderId) {
        return jdbc.queryForList("""
                SELECT ps.NAME FROM b_sale_order_payment p
                JOIN b_sale_pay_system_action ps ON ps.ID = p.PAY_SYSTEM_ID
                WHERE p.ORDER_ID = ? LIMIT 1""", String.class, orderId).stream().findFirst();
    }

    /** Служебная отгрузка (SYSTEM = 'Y') — не способ доставки, её пропускаем. */
    public Optional<String> delivery(long orderId) {
        return jdbc.queryForList("""
                SELECT d.NAME FROM b_sale_order_delivery sh
                JOIN b_sale_delivery_srv d ON d.ID = sh.DELIVERY_ID
                WHERE sh.ORDER_ID = ? AND sh.SYSTEM <> 'Y' LIMIT 1""", String.class, orderId).stream().findFirst();
    }

    /** Позиции. XML_ID товара на сайте — GUID номенклатуры 1С (обмен 1С → сайт), у предложений — «guid#guid». */
    public List<BasketItem> basket(long orderId) {
        return jdbc.query("""
                SELECT b.PRODUCT_ID, b.NAME, b.PRICE, b.QUANTITY, e.XML_ID
                FROM b_sale_basket b LEFT JOIN b_iblock_element e ON e.ID = b.PRODUCT_ID
                WHERE b.ORDER_ID = ? ORDER BY b.ID""", (rs, i) -> new BasketItem(rs.getLong(1), rs.getString(2),
                rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getString(5)), orderId);
    }

    public List<Long> orderIdsAfter(long lastId, List<String> sites) {
        String in = String.join(",", sites.stream().map(s -> "?").toList());
        Object[] args = new Object[sites.size() + 1];
        args[0] = lastId;
        for (int i = 0; i < sites.size(); i++) {
            args[i + 1] = sites.get(i);
        }
        return jdbc.queryForList("SELECT ID FROM b_sale_order WHERE ID > ? AND LID IN (" + in + ") ORDER BY ID",
                Long.class, args);
    }

    public Optional<FormResult> formResult(long id) {
        return jdbc.query("""
                SELECT r.ID, r.FORM_ID, f.NAME FROM b_form_result r JOIN b_form f ON f.ID = r.FORM_ID
                WHERE r.ID = ?""", (rs, i) -> new FormResult(rs.getLong(1), rs.getLong(2), rs.getString(3)), id)
                .stream().findFirst();
    }

    /** Ответы формы по SID поля: CLIENT_NAME / NAME / FIO, PHONE, EMAIL, PRODUCT_NAME, MESSAGE. */
    public Map<String, String> formAnswers(long resultId) {
        Map<String, String> out = new HashMap<>();
        jdbc.query("""
                SELECT ff.SID, a.USER_TEXT FROM b_form_result_answer a
                JOIN b_form_field ff ON ff.ID = a.FIELD_ID WHERE a.RESULT_ID = ?""", rs -> {
            if (rs.getString(2) != null && !rs.getString(2).isBlank()) {
                out.put(rs.getString(1), rs.getString(2).strip());
            }
        }, resultId);
        return out;
    }

    public List<Long> formResultIdsAfter(long lastId, List<Long> formIds) {
        if (formIds.isEmpty()) {
            return jdbc.queryForList("SELECT ID FROM b_form_result WHERE ID > ? ORDER BY ID", Long.class, lastId);
        }
        String in = String.join(",", formIds.stream().map(String::valueOf).toList());
        return jdbc.queryForList("SELECT ID FROM b_form_result WHERE ID > ? AND FORM_ID IN (" + in + ") ORDER BY ID",
                Long.class, lastId);
    }
}
