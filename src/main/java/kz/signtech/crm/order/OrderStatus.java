package kz.signtech.crm.order;

import java.util.EnumSet;
import java.util.Set;

/**
 * Жизненный цикл заказа — конечный автомат. Разрешённые переходы описаны здесь, в одном месте,
 * а не разбросаны по if-ам в сервисах.
 */
public enum OrderStatus {
    NEW("Новый"),
    PROCESSING("В работе"),
    AWAITING_PAYMENT("Ждёт оплату"),
    ASSEMBLING("Сборка"),
    SHIPPING("Доставка"),
    DONE("Выполнен"),
    CANCELLED("Отменён");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public Set<OrderStatus> allowedNext() {
        return switch (this) {
            case NEW -> EnumSet.of(PROCESSING, CANCELLED);
            case PROCESSING -> EnumSet.of(AWAITING_PAYMENT, ASSEMBLING, CANCELLED);
            case AWAITING_PAYMENT -> EnumSet.of(PROCESSING, ASSEMBLING, CANCELLED);
            case ASSEMBLING -> EnumSet.of(SHIPPING, DONE, CANCELLED);
            case SHIPPING -> EnumSet.of(DONE, CANCELLED);
            case DONE, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canMoveTo(OrderStatus next) {
        return allowedNext().contains(next);
    }

    public boolean isFinal() {
        return this == DONE || this == CANCELLED;
    }

    /** Состав заказа можно менять, пока его не начали собирать. */
    public boolean itemsEditable() {
        return this == NEW || this == PROCESSING || this == AWAITING_PAYMENT;
    }
}
