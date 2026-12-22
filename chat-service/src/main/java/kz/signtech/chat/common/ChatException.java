package kz.signtech.chat.common;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Бизнес-ошибка → ответ application/problem+json с кодом в поле code (фронт показывает detail). */
public class ChatException extends ErrorResponseException {

    public ChatException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    public static ChatException notFound(long id) {
        return new ChatException(HttpStatus.NOT_FOUND, "not_found", "Диалог #" + id + " не найден");
    }

    public static ChatException conflict(String code, String detail) {
        return new ChatException(HttpStatus.CONFLICT, code, detail);
    }

    public static ChatException forbidden(String detail) {
        return new ChatException(HttpStatus.FORBIDDEN, "forbidden", detail);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(status, detail);
        p.setType(URI.create("urn:crm:" + code));
        p.setProperty("code", code);
        return p;
    }
}
