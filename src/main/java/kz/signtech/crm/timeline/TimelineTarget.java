package kz.signtech.crm.timeline;

import kz.signtech.crm.security.CurrentUser;

/**
 * Сущность, у которой есть лента (комментарии + история).
 * Каждый модуль сам решает, может ли пользователь её видеть.
 */
public interface TimelineTarget {

    EntityType entityType();

    /** Бросает NotFoundException / AccessDeniedException, если запись недоступна. */
    void checkVisible(long id, CurrentUser user);
}
