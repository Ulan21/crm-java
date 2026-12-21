package kz.signtech.notification.crm;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/** Декларативный HTTP-клиент к внутреннему API CRM (HTTP Interface из Spring 6+, аналог Feign). */
@HttpExchange("/internal")
interface CrmClient {

    @GetExchange("/managers/{id}")
    ManagerContact manager(@PathVariable long id);

    record ManagerContact(Long id, String fullName, String phone, boolean active) {
    }
}
