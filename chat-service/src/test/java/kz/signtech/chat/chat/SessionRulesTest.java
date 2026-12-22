package kz.signtech.chat.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SessionRulesTest {

    @Test
    void weekdayCountsFully() {
        // вт 10:00 → ср 10:00 по Алматы
        assertThat(SessionRules.withoutWeekends(almaty("2026-12-22T10:00"), almaty("2026-12-23T10:00")))
                .isEqualTo(Duration.ofHours(24));
    }

    @Test
    void weekendIsNotCounted() {
        // пт 18:00 → пн 18:00: суббота и воскресенье не считаются — прошло 24 рабочих часа
        assertThat(SessionRules.withoutWeekends(almaty("2026-12-18T18:00"), almaty("2026-12-21T18:00")))
                .isEqualTo(Duration.ofHours(24));
        // пт 18:00 → пн 10:00 — ещё 16 часов, сессия жива
        assertThat(SessionRules.withoutWeekends(almaty("2026-12-18T18:00"), almaty("2026-12-21T10:00")))
                .isEqualTo(Duration.ofHours(16));
    }

    @Test
    void messageOnSaturdayWaitsUntilMonday() {
        assertThat(SessionRules.withoutWeekends(almaty("2026-12-19T12:00"), almaty("2026-12-21T00:00")))
                .isZero();
    }

    @Test
    void veryOldChatIsAlwaysExpired() {
        assertThat(SessionRules.withoutWeekends(almaty("2026-11-01T10:00"), almaty("2026-12-22T10:00")))
                .isGreaterThan(Duration.ofDays(100));
    }

    private static Instant almaty(String local) {
        return java.time.LocalDateTime.parse(local).toInstant(SessionRules.ALMATY);
    }
}
