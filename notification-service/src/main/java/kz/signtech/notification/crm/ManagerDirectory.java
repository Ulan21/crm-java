package kz.signtech.notification.crm;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Имя менеджера для текста уведомления — синхронный вызов CRM.
 * Retry — на случай единичного сбоя; circuit breaker — если CRM лежит: после серии ошибок
 * перестаём туда ходить на 30 секунд и сразу отдаём запасной вариант.
 * Уведомление при этом всё равно уходит, просто с «менеджер #5» вместо имени.
 */
@Service
public class ManagerDirectory {

    private static final Logger log = LoggerFactory.getLogger(ManagerDirectory.class);

    private final CrmClient crm;

    ManagerDirectory(CrmClient crm) {
        this.crm = crm;
    }

    @Retry(name = "crm")
    @CircuitBreaker(name = "crm", fallbackMethod = "unknown")
    public Optional<String> nameOf(long managerId) {
        return Optional.ofNullable(crm.manager(managerId).fullName());
    }

    @SuppressWarnings("unused")
    private Optional<String> unknown(long managerId, Throwable error) {
        log.warn("CRM не отдала менеджера #{}: {}", managerId, error.toString());
        return Optional.empty();
    }
}
