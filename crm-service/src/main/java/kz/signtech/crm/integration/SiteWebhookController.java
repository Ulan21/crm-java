package kz.signtech.crm.integration;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.integration.SitePayloads.Accepted;
import kz.signtech.crm.integration.SitePayloads.SiteLead;
import kz.signtech.crm.integration.SitePayloads.SiteOrder;
import kz.signtech.crm.lead.LeadService;
import kz.signtech.crm.lead.LeadService.IntegrationResult;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Вебхуки сайта и мобильного приложения (заголовок X-Webhook-Secret).
 * Сайт может прислать один и тот же заказ дважды (ретрай после таймаута) — второй раз вернём 200 и тот же id.
 */
@Tag(name = "Интеграция: сайт")
@RestController
@RequestMapping("/api/integration/site")
public class SiteWebhookController {

    private final SiteOrderImporter orderImporter;
    private final LeadService leads;

    public SiteWebhookController(SiteOrderImporter orderImporter, LeadService leads) {
        this.orderImporter = orderImporter;
        this.leads = leads;
    }

    @Operation(summary = "Новый заказ с сайта")
    @PostMapping("/orders")
    public ResponseEntity<Accepted> order(@Valid @RequestBody SiteOrder payload) {
        Accepted result;
        try {
            result = orderImporter.importOrder(payload);
        } catch (DataIntegrityViolationException race) {
            // Два одинаковых вебхука пришли одновременно: второй упёрся в UNIQUE(external_id)
            result = orderImporter.findExisting(payload.externalId()).orElseThrow(() -> race);
        }
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }

    @Operation(summary = "Новая заявка с сайта")
    @PostMapping("/leads")
    public ResponseEntity<Accepted> lead(@Valid @RequestBody SiteLead p) {
        IntegrationResult r = leads.createFromIntegration(p.externalId(),
                p.source() == null ? SalesChannel.SITE : p.source(), p.name(), p.phone(), p.email(), p.branchCode(),
                p.formName(), p.productName(), p.message());
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new Accepted(r.id(), r.created()));
    }
}
