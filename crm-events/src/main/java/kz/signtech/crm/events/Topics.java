package kz.signtech.crm.events;

/** Топики Kafka. Ключ сообщения — id сущности: события одного заказа попадают в одну партицию и идут по порядку. */
public final class Topics {

    public static final String ORDERS = "crm.order-events";
    public static final String LEADS = "crm.lead-events";
    public static final String DLT_SUFFIX = "-dlt";

    private Topics() {
    }

    public static String forAggregate(String aggregateType) {
        return switch (aggregateType) {
            case OrderEvents.AGGREGATE -> ORDERS;
            case LeadEvents.AGGREGATE -> LEADS;
            default -> throw new IllegalArgumentException("Нет топика для " + aggregateType);
        };
    }
}
