package kz.signtech.chat.chat;

import jakarta.validation.Valid;
import java.util.List;
import kz.signtech.chat.chat.ChatDtos.AssignRequest;
import kz.signtech.chat.chat.ChatDtos.ChatDto;
import kz.signtech.chat.chat.ChatDtos.CloseMessageSettings;
import kz.signtech.chat.chat.ChatDtos.CloseRequest;
import kz.signtech.chat.chat.ChatDtos.MessageDto;
import kz.signtech.chat.chat.ChatDtos.PageDto;
import kz.signtech.chat.chat.ChatDtos.SendRequest;
import kz.signtech.chat.chat.ChatDtos.UnreadTotal;
import kz.signtech.chat.security.CurrentUser;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Раздел «Чаты» (через gateway: /api/chats). */
@RestController
@RequestMapping("/api/chats")
public class ChatController {

    private final ChatService chats;

    public ChatController(ChatService chats) {
        this.chats = chats;
    }

    @GetMapping
    public PageDto<ChatDto> list(@RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) Long channel, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean closed,
            @PageableDefault(size = 50, sort = "lastMessageAt", direction = Sort.Direction.DESC) Pageable pageable,
            @AuthenticationPrincipal Jwt jwt) {
        return chats.list(mine, channel, q, closed, pageable, CurrentUser.from(jwt));
    }

    @GetMapping("/unread-total")
    public UnreadTotal unread(@AuthenticationPrincipal Jwt jwt) {
        return new UnreadTotal(chats.unreadTotal(CurrentUser.from(jwt)));
    }

    @GetMapping("/close-message")
    public CloseMessageSettings closeMessage() {
        return chats.closeMessageSettings();
    }

    @PatchMapping("/close-message")
    public CloseMessageSettings updateCloseMessage(@Valid @RequestBody CloseMessageSettings body,
            @AuthenticationPrincipal Jwt jwt) {
        return chats.updateCloseMessage(body, CurrentUser.from(jwt));
    }

    @GetMapping("/{id}")
    public ChatDto get(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return chats.get(id, CurrentUser.from(jwt));
    }

    @GetMapping("/{id}/messages")
    public List<MessageDto> messages(@PathVariable long id, @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") int limit, @AuthenticationPrincipal Jwt jwt) {
        return chats.messages(id, before, limit, CurrentUser.from(jwt));
    }

    /** 202: сообщение в очереди отправки, статус доставки придёт вебхуком. */
    @PostMapping("/{id}/messages")
    public ResponseEntity<MessageDto> send(@PathVariable long id, @Valid @RequestBody SendRequest req,
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(chats.send(id, req.text(), CurrentUser.from(jwt)));
    }

    @PostMapping("/{id}/assign")
    public ChatDto assign(@PathVariable long id, @RequestBody AssignRequest req, @AuthenticationPrincipal Jwt jwt) {
        return chats.assign(id, req.managerId(), CurrentUser.from(jwt));
    }

    @PostMapping("/{id}/close")
    public ChatDto close(@PathVariable long id, @RequestBody(required = false) CloseRequest req,
            @AuthenticationPrincipal Jwt jwt) {
        return chats.close(id, req != null && Boolean.TRUE.equals(req.silent()), CurrentUser.from(jwt));
    }

    @PostMapping("/{id}/read")
    public ChatDto read(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return chats.markRead(id, CurrentUser.from(jwt));
    }
}
