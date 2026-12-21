package kz.signtech.notification.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Журнал отправленных уведомлений — для админа (через gateway: /api/notifications). */
@RestController
@RequestMapping("/api/notifications")
@PreAuthorize("hasAuthority('SECTION_MANAGERS')")
public class NotificationController {

    private final NotificationRepository repository;

    public NotificationController(NotificationRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public PageDto list(@PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.DESC) Pageable p) {
        Page<NotificationRecord> page = repository.findAll(p);
        return new PageDto(page.getContent().stream()
                .map(n -> new NotificationDto(n.getId(), n.getEventId(), n.getEventType(), n.getChannel(), n.getText(),
                        n.getCreatedAt()))
                .toList(), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public record NotificationDto(Long id, UUID eventId, String eventType, String channel, String text,
            Instant createdAt) {
    }

    public record PageDto(List<NotificationDto> items, int page, int size, long total) {
    }
}
