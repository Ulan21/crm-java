package kz.signtech.crm.outbox;

/** Топики Kafka. Ключ сообщения — id сущности: события одного заказа попадают в одну партицию и идут по порядку. */
public final class Topics {

    public static final String ORDERS = "crm.order-events";
    public static final String LEADS = "crm.lead-events";

    private Topics() {
    }

    static String forAggregate(String aggregateType) {
        return switch (aggregateType) {
            case "ORDER" -> ORDERS;
            case "LEAD" -> LEADS;
            default -> throw new IllegalArgumentException("Нет топика для " + aggregateType);
        };
    }
}
