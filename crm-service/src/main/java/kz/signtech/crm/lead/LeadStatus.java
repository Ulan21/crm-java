package kz.signtech.crm.lead;

public enum LeadStatus {
    /** Ждёт в очереди. */
    NEW,
    /** Менеджер взял и обрабатывает. */
    IN_WORK,
    /** Превращена в заказ. */
    CONVERTED,
    /** Спам, дубль, клиент передумал. */
    REJECTED
}
