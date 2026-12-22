package kz.signtech.chat.chat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Сколько «рабочего» времени прошло: субботы и воскресенья (по Алматы) не считаются —
 * сообщение, пришедшее в пятницу вечером, доживает до вторника и не уходит другому менеджеру.
 */
public final class SessionRules {

    /** Алматы — UTC+5 круглый год. */
    static final ZoneOffset ALMATY = ZoneOffset.ofHours(5);

    private SessionRules() {
    }

    public static Duration withoutWeekends(Instant start, Instant now) {
        if (start == null || !now.isAfter(start)) {
            return Duration.ZERO;
        }
        if (Duration.between(start, now).toDays() > 14) {
            return Duration.ofDays(3650);   // очень старый чат — точно новая сессия
        }
        LocalDateTime cur = LocalDateTime.ofInstant(start, ALMATY);
        LocalDateTime end = LocalDateTime.ofInstant(now, ALMATY);
        Duration total = Duration.ZERO;
        while (cur.isBefore(end)) {
            LocalDateTime midnight = LocalDate.from(cur).plusDays(1).atStartOfDay();
            LocalDateTime segmentEnd = end.isBefore(midnight) ? end : midnight;
            if (cur.getDayOfWeek().getValue() <= 5) {
                total = total.plus(Duration.between(cur, segmentEnd));
            }
            cur = segmentEnd;
        }
        return total;
    }
}
