package kz.signtech.chat.chatapp;

/** Куда уходит ответ. Возвращает id сообщения у провайдера — по нему придут статусы доставки. */
public interface MessageSender {

    String sendText(String extChatId, String text);

    /** Ошибка, которую повтор не исправит (4xx от ChatApp, кроме 401/429). */
    class PermanentFailure extends RuntimeException {

        public PermanentFailure(String message) {
            super(message);
        }
    }
}
