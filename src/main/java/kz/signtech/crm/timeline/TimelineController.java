package kz.signtech.crm.timeline;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.timeline.TimelineDtos.CommentDto;
import kz.signtech.crm.timeline.TimelineDtos.CommentRequest;
import kz.signtech.crm.timeline.TimelineDtos.HistoryDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Комментарии и история для заказов, заявок и клиентов: /api/orders/5/comments и т.п. */
@Tag(name = "Лента: комментарии и история")
@RestController
@RequestMapping("/api/{type:orders|leads|clients}/{id}")
public class TimelineController {

    private final TimelineService service;

    public TimelineController(TimelineService service) {
        this.service = service;
    }

    @GetMapping("/comments")
    public List<CommentDto> comments(@PathVariable String type, @PathVariable long id, CurrentUser user) {
        return service.comments(EntityType.fromPath(type), id, user);
    }

    @PostMapping("/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentDto addComment(@PathVariable String type, @PathVariable long id,
            @Valid @RequestBody CommentRequest req, CurrentUser user) {
        return service.addComment(EntityType.fromPath(type), id, req.text(), user);
    }

    @GetMapping("/history")
    public List<HistoryDto> history(@PathVariable String type, @PathVariable long id, CurrentUser user) {
        return service.history(EntityType.fromPath(type), id, user);
    }
}
