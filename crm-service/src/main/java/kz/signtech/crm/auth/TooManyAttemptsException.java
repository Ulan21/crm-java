package kz.signtech.crm.auth;

import java.time.Duration;

class TooManyAttemptsException extends RuntimeException {

    private final Duration retryAfter;

    TooManyAttemptsException(Duration retryAfter) {
        super("Слишком много неудачных попыток. Повторите через " + Math.max(1, retryAfter.toMinutes()) + " мин.");
        this.retryAfter = retryAfter;
    }

    Duration getRetryAfter() {
        return retryAfter;
    }
}
