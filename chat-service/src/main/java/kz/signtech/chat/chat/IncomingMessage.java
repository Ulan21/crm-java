package kz.signtech.chat.chat;

import java.time.Instant;

/**
 * Сообщение из вебхука, уже разобранное. Приходят оба направления: ChatApp присылает и наши ответы,
 * и то, что менеджер набрал прямо на телефоне с WhatsApp Business.
 *
 * @param fromApi  исходящее отправлено через API (из CRM), а не с телефона
 * @param sender   автор в группе (для входящих групповых)
 */
public record IncomingMessage(String extChatId, boolean group, MessageDirection direction, boolean fromApi,
        String externalId, String kind, String text, String mediaUrl, String fileName, Instant at, String sender,
        String phone, String contactName, MessageStatus status) {
}
