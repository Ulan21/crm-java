package kz.signtech.chat.chatapp;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Учётка ChatApp не задана (локально, демо): сообщение «уходит» в лог. */
class LogSender implements MessageSender {

    private static final Logger log = LoggerFactory.getLogger(LogSender.class);

    @Override
    public String sendText(String extChatId, String text) {
        log.info("[ChatApp выключен] → {}: {}", extChatId, text);
        return "LOCAL" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
    }
}
