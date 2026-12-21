package kz.signtech.crm.common.error;

/** Конфликт с уже существующими данными (дубль логина, телефона, артикула). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
