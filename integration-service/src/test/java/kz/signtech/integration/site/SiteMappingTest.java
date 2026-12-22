package kz.signtech.integration.site;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import kz.signtech.integration.site.BitrixDb.BasketItem;
import kz.signtech.integration.site.BitrixDb.Order;
import kz.signtech.integration.site.BitrixDb.User;
import org.junit.jupiter.api.Test;

class SiteMappingTest {

    @Test
    void contactsFallBackToProfileAndLogin() {
        var c = SiteMapping.contacts(Map.of("FIO", "", "CITY", ""),
                new User("Асель", "Нурланова", "a@example.com", "", "+77011234567", "Алматы"));

        assertThat(c.name()).isEqualTo("Асель Нурланова");
        assertThat(c.phone()).isEqualTo("+77011234567");   // вход по номеру: телефон только в логине
        assertThat(c.city()).isEqualTo("Алматы");
    }

    @Test
    void deliveryNamesOfTheSite() {
        assertThat(SiteMapping.deliveryType("Самовывоз")).isEqualTo("PICKUP");
        assertThat(SiteMapping.deliveryType("Грузовой")).isEqualTo("TRANSPORT_COMPANY");
        assertThat(SiteMapping.deliveryType("Яндекс Доставка")).isEqualTo("COURIER");
        assertThat(SiteMapping.deliveryType("Без доставки")).isNull();
    }

    @Test
    void offerXmlIdGivesProductGuid() {
        assertThat(SiteMapping.guid("35A1C0DE-1111-11ee-948e-000c2901b98a#35a1c0de-2222-11ee-948e-000c2901b98a"))
                .isEqualTo("35a1c0de-1111-11ee-948e-000c2901b98a");
        assertThat(SiteMapping.guid("12345")).isNull();
    }

    @Test
    void mobileOrderTakesDataFromComments() {
        var o = new Order(9, "as", "1009", new BigDecimal("25000"), "KZT", false, false, "N", null, "", """
                Имя: Данияр
                Телефон: +7 701 555 44 33
                Email: d@example.com
                Адрес: Алматы, Братская 33/1
                Доставка: Самовывоз
                Оплата: Kaspi
                #META {"dl":"Самовывоз","pl":"Kaspi","lat":43.2}""", "");

        Map<String, Object> p = SiteMapping.order(o, Map.of("EMAIL", "mobile.guest@signtech.kz"), null, null, null,
                List.of(new BasketItem(82807, "Акрил 3мм", new BigDecimal("22000"), BigDecimal.ONE,
                        "35a1c0de-0000-11ee-948e-000c2901b98a")), "ALA");

        assertThat(p).containsEntry("source", "MOBILE_APP").containsEntry("customerName", "Данияр")
                .containsEntry("phone", "+7 701 555 44 33").containsEntry("email", "d@example.com")
                .containsEntry("deliveryType", "PICKUP").containsEntry("externalId", "bitrix-9");
        assertThat((String) p.get("comment")).contains("Оплата: Kaspi").contains("Доставка: Самовывоз");
    }
}
