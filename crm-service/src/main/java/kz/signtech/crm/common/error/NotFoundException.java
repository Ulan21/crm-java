package kz.signtech.crm.common.error;

public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }

    public static NotFoundException of(String entity, Object id) {
        return new NotFoundException("Не найдено: " + entity.toLowerCase() + " #" + id);
    }
}
