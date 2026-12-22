package kz.signtech.integration.runs;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import kz.signtech.integration.onec.OneCSync;
import kz.signtech.integration.site.SiteSync;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/exchange")
public class IntegrationController {

    private final OneCSync onec;
    private final kz.signtech.integration.onec.CatalogExclusions exclusions;
    private final ObjectProvider<SiteSync> site;
    private final SyncRuns runs;

    public IntegrationController(OneCSync onec, kz.signtech.integration.onec.CatalogExclusions exclusions,
            ObjectProvider<SiteSync> site, SyncRuns runs) {
        this.onec = onec;
        this.exclusions = exclusions;
        this.site = site;
        this.runs = runs;
    }

    @GetMapping("/runs")
    public List<SyncRuns.Run> runs(@RequestParam(defaultValue = "30") int limit) {
        return runs.recent(Math.clamp(limit, 1, 200));
    }

    @PostMapping("/1c/catalog/sync")
    public Map<String, Object> catalog() {
        return onec.syncCatalog("MANUAL");
    }

    @PostMapping("/1c/stock/sync")
    public Map<String, Object> stock() {
        return onec.syncStock("MANUAL");
    }

    /** Убрать позиции 1С из каталога или вернуть (как «Убрать из прайса» в боевой CRM). */
    @PostMapping("/1c/exclude")
    public Map<String, Object> exclude(@RequestBody ExcludeRequest body,
            @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.oauth2.jwt.Jwt jwt) {
        int n = exclusions.set(body.guids() == null ? List.of() : body.guids(), body.excluded() == null || body.excluded(),
                Long.valueOf(jwt.getSubject()));
        return Map.of("changed", n);
    }

    public record ExcludeRequest(List<String> guids, Boolean excluded) {
    }

    @PostMapping("/site/reconcile")
    public Map<String, Object> reconcile() {
        return siteSync().reconcile("MANUAL");
    }

    /** Сайт после оформления заказа: «подтяни заказ N». Как /webhooks/order в боевой CRM. */
    @PostMapping("/bitrix/order")
    public Map<String, Object> order(@RequestBody Map<String, Long> body) {
        return Map.of("result", siteSync().syncOrder(required(body, "orderId")));
    }

    @PostMapping("/bitrix/form")
    public Map<String, Object> form(@RequestBody Map<String, Long> body) {
        return Map.of("result", siteSync().syncForm(required(body, "resultId")));
    }

    private SiteSync siteSync() {
        return Optional.ofNullable(site.getIfAvailable())
                .orElseThrow(() -> new IllegalStateException("Обмен с сайтом выключен (BITRIX_ENABLED=false)"));
    }

    private static long required(Map<String, Long> body, String key) {
        Long v = body.get(key);
        if (v == null || v <= 0) {
            throw new IllegalArgumentException("Нужен " + key);
        }
        return v;
    }

    @ExceptionHandler(SyncRuns.AlreadyRunning.class)
    ResponseEntity<ProblemDetail> running(SyncRuns.AlreadyRunning e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ProblemDetail> disabled(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> bad(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /** 1С или CRM не ответили — это их сбой, не наш: 502 с понятным текстом, подробности в журнале запусков. */
    @ExceptionHandler(RestClientException.class)
    ResponseEntity<ProblemDetail> upstream(RestClientException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "Внешняя система не ответила: " + e.getMostSpecificCause().getMessage()));
    }
}
