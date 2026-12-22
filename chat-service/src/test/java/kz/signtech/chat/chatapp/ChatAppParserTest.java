package kz.signtech.chat.chatapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import kz.signtech.chat.chat.IncomingMessage;
import kz.signtech.chat.chat.MessageDirection;
import kz.signtech.chat.chat.MessageStatus;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChatAppParserTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void inboundText() {
        IncomingMessage m = parse("""
                {"id":"false_77011234567@c.us_3EB0A1B2C3","type":"text","time":1766383200,
                 "fromMe":false,"fromUser":{"id":"77011234567@c.us","name":"Асель","phone":"77011234567"},
                 "chat":{"id":"77011234567@c.us","phone":"77011234567","name":"Асель"},
                 "message":{"text":"Здравствуйте, есть LED-модули P10?"}}""");

        assertThat(m.extChatId()).isEqualTo("77011234567@c.us");
        assertThat(m.direction()).isEqualTo(MessageDirection.IN);
        assertThat(m.externalId()).isEqualTo("3EB0A1B2C3");
        assertThat(m.kind()).isEqualTo("text");
        assertThat(m.text()).isEqualTo("Здравствуйте, есть LED-модули P10?");
        assertThat(m.phone()).isEqualTo("77011234567");
        assertThat(m.contactName()).isEqualTo("Асель");
        assertThat(m.at()).isEqualTo(Instant.ofEpochSecond(1766383200));
        assertThat(m.group()).isFalse();
    }

    @Test
    void outgoingFromPhoneIsMarked() {
        IncomingMessage m = parse("""
                {"id":"3EB0FF","fromMe":true,"fromApi":false,"status":"delivered","chatId":"77011234567@c.us",
                 "type":"text","message":{"text":"Есть, 12 500 ₸"}}""");

        assertThat(m.direction()).isEqualTo(MessageDirection.OUT);
        assertThat(m.fromApi()).isFalse();
        assertThat(m.status()).isEqualTo(MessageStatus.DELIVERED);
    }

    @Test
    void mediaKindsAndLabels() {
        assertThat(parse("""
                {"id":"1","chatId":"7@c.us","type":"file","message":{"file":{"contentType":"image/jpeg","link":"https://x/1.jpg"}}}""")
                .kind()).isEqualTo("image");
        assertThat(parse("""
                {"id":"2","chatId":"7@c.us","type":"ptt","message":{}}""").kind()).isEqualTo("audio");
        IncomingMessage doc = parse("""
                {"id":"3","chatId":"7@c.us","type":"file","message":{"file":{"contentType":"application/pdf","name":"Счёт.pdf","link":"https://x/s.pdf"}}}""");
        assertThat(doc.kind()).isEqualTo("document");
        assertThat(doc.fileName()).isEqualTo("Счёт.pdf");
        assertThat(doc.mediaUrl()).isEqualTo("https://x/s.pdf");
    }

    @Test
    void callAndLocationTexts() {
        assertThat(parse("""
                {"id":"4","chatId":"7@c.us","type":"call","message":{}}""").text()).isEqualTo("📞 Звонок WhatsApp");
        assertThat(parse("""
                {"id":"5","chatId":"7@c.us","type":"location","message":{"location":{"lat":"43.25","lng":"76.92"}}}""")
                .text()).isEqualTo("📍 Геолокация 43.25,76.92");
        assertThat(parse("""
                {"id":"6","chatId":"7@c.us","type":"poll","message":{}}""").text()).isEqualTo("[poll]");
    }

    @Test
    void groupMessageKeepsAuthor() {
        IncomingMessage m = parse("""
                {"id":"7","chatId":"120363000000@g.us","type":"text","fromUser":{"name":"Ерлан","phone":"77019998877"},
                 "message":{"text":"Привезли"}}""");

        assertThat(m.group()).isTrue();
        assertThat(m.sender()).isEqualTo("Ерлан");
        assertThat(m.phone()).isNull();
    }

    @Test
    void longAndShortIdsAreTheSame() {
        assertThat(ChatAppParser.normalizeId("true_77011234567@c.us_3EB0ABC_77019998877@c.us")).isEqualTo("3EB0ABC");
        assertThat(ChatAppParser.normalizeId("3EB0ABC")).isEqualTo("3EB0ABC");
    }

    private IncomingMessage parse(String s) {
        return ChatAppParser.parse(json.readTree(s));
    }
}
