package kz.signtech.crm.timeline;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class TimelineDtos {

    private TimelineDtos() {
    }

    public record CommentRequest(@NotBlank @Size(max = 4000) String text) {
    }

    public record CommentDto(Long id, Long authorId, String authorName, String text, Instant createdAt) {

        static CommentDto of(Comment c) {
            return new CommentDto(c.getId(), c.getAuthor().getId(), c.getAuthor().getFullName(), c.getText(),
                    c.getCreatedAt());
        }
    }

    public record HistoryDto(Long id, Long actorId, String action, String details, Instant createdAt) {

        static HistoryDto of(HistoryEntry h) {
            return new HistoryDto(h.getId(), h.getActorId(), h.getAction(), h.getDetails(), h.getCreatedAt());
        }
    }
}
