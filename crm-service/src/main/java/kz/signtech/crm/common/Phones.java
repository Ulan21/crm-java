package kz.signtech.crm.common;

import java.util.Optional;

/**
 * Нормализация казахстанских номеров к виду 7XXXXXXXXXX.
 * Клиенты пишут «8 701 123-45-67», «+7(701)1234567», «701 123 4567» — в базе это один человек.
 */
public final class Phones {

    private Phones() {
    }

    public static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() == 10) {
            digits = "7" + digits;
        } else if (digits.length() == 11 && digits.startsWith("8")) {
            digits = "7" + digits.substring(1);
        }
        if (digits.length() != 11 || !digits.startsWith("7")) {
            return Optional.empty();
        }
        return Optional.of(digits);
    }

    /**
     * Цифры из поисковой строки, приведённые к формату базы: «8 777 12» → «777712».
     * Пусто, если цифр меньше четырёх — по ним искать бессмысленно.
     */
    public static Optional<String> searchDigits(String query) {
        if (query == null) {
            return Optional.empty();
        }
        String digits = query.replaceAll("\\D", "");
        if (digits.length() < 4) {
            return Optional.empty();
        }
        if (digits.length() > 10 && (digits.startsWith("8") || digits.startsWith("7"))) {
            digits = digits.substring(1);
        } else if (digits.startsWith("8")) {
            digits = "7" + digits.substring(1);
        }
        return Optional.of(digits);
    }
}
