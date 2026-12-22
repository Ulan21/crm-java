package kz.signtech.chat.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MessageStatusTest {

    @Test
    void statusOnlyMovesForward() {
        assertThat(MessageStatus.SENT.canMoveTo(MessageStatus.DELIVERED)).isTrue();
        assertThat(MessageStatus.READ.canMoveTo(MessageStatus.DELIVERED)).isFalse();   // опоздавший вебхук
        assertThat(MessageStatus.DELIVERED.canMoveTo(MessageStatus.FAILED)).isFalse();
        assertThat(MessageStatus.FAILED.canMoveTo(MessageStatus.READ)).isFalse();
    }

    @Test
    void chatAppNames() {
        assertThat(MessageStatus.fromChatApp("viewed")).isEqualTo(MessageStatus.READ);
        assertThat(MessageStatus.fromChatApp("error")).isEqualTo(MessageStatus.FAILED);
        assertThat(MessageStatus.fromChatApp("something")).isNull();
    }
}
