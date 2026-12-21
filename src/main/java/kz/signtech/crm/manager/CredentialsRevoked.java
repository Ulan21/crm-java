package kz.signtech.crm.manager;

/**
 * Пароль сменён/сброшен или учётка отключена — все сессии сотрудника должны быть закрыты.
 * Публикуется внутри транзакции; модуль auth отзывает refresh-токены в ней же.
 */
public record CredentialsRevoked(Long managerId) {
}
