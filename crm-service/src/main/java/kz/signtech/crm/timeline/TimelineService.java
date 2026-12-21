package kz.signtech.crm.timeline;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import kz.signtech.crm.manager.ManagerRepository;
import kz.signtech.crm.security.CurrentUser;
import kz.signtech.crm.timeline.TimelineDtos.CommentDto;
import kz.signtech.crm.timeline.TimelineDtos.HistoryDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TimelineService {

    private final Map<EntityType, TimelineTarget> targets = new EnumMap<>(EntityType.class);
    private final CommentRepository comments;
    private final HistoryService history;
    private final ManagerRepository managers;
    private final Clock clock;

    TimelineService(List<TimelineTarget> targets, CommentRepository comments, HistoryService history,
            ManagerRepository managers, Clock clock) {
        targets.forEach(t -> this.targets.put(t.entityType(), t));
        this.comments = comments;
        this.history = history;
        this.managers = managers;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CommentDto> comments(EntityType type, long id, CurrentUser user) {
        target(type).checkVisible(id, user);
        return comments.findByEntityTypeAndEntityIdOrderByCreatedAtAscIdAsc(type, id).stream()
                .map(CommentDto::of)
                .toList();
    }

    @Transactional
    public CommentDto addComment(EntityType type, long id, String text, CurrentUser user) {
        target(type).checkVisible(id, user);
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        Comment saved = comments.save(new Comment(type, id, managers.getReferenceById(user.id()), text.trim(), now));
        history.record(type, id, user.id(), "comment_added", null);
        return CommentDto.of(comments.findById(saved.getId()).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<HistoryDto> history(EntityType type, long id, CurrentUser user) {
        target(type).checkVisible(id, user);
        return history.list(type, id).stream().map(HistoryDto::of).toList();
    }

    private TimelineTarget target(EntityType type) {
        TimelineTarget t = targets.get(type);
        if (t == null) {
            throw new IllegalStateException("Нет обработчика ленты для " + type);
        }
        return t;
    }
}
