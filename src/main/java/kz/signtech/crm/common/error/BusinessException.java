package kz.signtech.crm.common.error;

/** Нарушение бизнес-правила: запрос корректный, но действие сейчас недопустимо. */
public class BusinessException extends RuntimeException {

    private final String code;

    public BusinessException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
