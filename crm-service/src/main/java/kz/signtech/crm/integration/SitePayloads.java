package kz.signtech.crm.integration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.order.DeliveryType;

/** Форматы вебхуков сайта и мобильного приложения. */
public final class SitePayloads {

    private SitePayloads() {
    }

    public record SiteOrder(
            @NotBlank @Size(max = 64) String externalId,
            SalesChannel source,
            @Size(max = 255) String customerName,
            @NotBlank String phone,
            String email,
            String city,
            /** Код филиала (ALA, AST...). Неизвестный код — заказ попадёт в «без филиала». */
            String branchCode,
            DeliveryType deliveryType,
            String address,
            String comment,
            @NotEmpty List<@Valid SiteOrderItem> items) {
    }

    public record SiteOrderItem(
            /** Артикул: если есть в каталоге — позиция связывается с товаром. */
            String sku,
            /** GUID номенклатуры 1С (XML_ID товара на сайте) — точнее артикула, проверяется первым. */
            String externalId,
            @NotBlank String name,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @NotNull @DecimalMin("0.001") BigDecimal quantity) {
    }

    public record SiteLead(
            @NotBlank @Size(max = 64) String externalId,
            SalesChannel source,
            String name,
            @NotBlank String phone,
            String email,
            String branchCode,
            String formName,
            String productName,
            String message) {
    }

    public record Accepted(Long id, boolean created) {
    }
}
