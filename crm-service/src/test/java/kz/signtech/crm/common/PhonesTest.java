package kz.signtech.crm.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PhonesTest {

    @ParameterizedTest
    @CsvSource({
        "8 701 123-45-67, 77011234567",
        "+7(701)1234567, 77011234567",
        "701 123 4567, 77011234567",
        "77011234567, 77011234567"
    })
    void normalizesKazakhNumbers(String raw, String expected) {
        assertThat(Phones.normalize(raw)).contains(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"123", "+1 202 555 0100 99", "abc"})
    void rejectsGarbage(String raw) {
        assertThat(Phones.normalize(raw)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "8777123, 7777123",
        "87771234567, 7771234567",
        "+7 777 123 45 67, 7771234567",
        "4567, 4567"
    })
    void searchDigitsMatchStoredFormat(String query, String expected) {
        assertThat(Phones.searchDigits(query)).contains(expected);
        // то, что ищем, должно быть подстрокой номера в базе
        assertThat("77771234567").contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ерлан", "12", "+7"})
    void searchDigitsIgnoresShortInput(String query) {
        assertThat(Phones.searchDigits(query)).isEmpty();
    }
}
