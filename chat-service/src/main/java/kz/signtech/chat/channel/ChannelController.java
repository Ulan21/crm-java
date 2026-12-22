package kz.signtech.chat.channel;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import kz.signtech.chat.common.ChatException;
import kz.signtech.chat.security.CurrentUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Каналы и их менеджеры (кто видит канал и кто стоит в очереди автораспределения). */
@RestController
@RequestMapping("/api/chats/channels")
public class ChannelController {

    private final ChannelService channels;

    public ChannelController(ChannelService channels) {
        this.channels = channels;
    }

    @GetMapping
    public List<ChannelDto> list() {
        return channels.all().stream().map(this::toDto).toList();
    }

    @PutMapping("/{id}/managers")
    public ChannelDto managers(@PathVariable long id, @Valid @RequestBody ManagersRequest req,
            @AuthenticationPrincipal Jwt jwt) {
        if (!CurrentUser.from(jwt).isHead()) {
            throw ChatException.forbidden("Состав канала меняет руководитель");
        }
        channels.replaceManagers(id, req.autoAssign(), req.managers().stream()
                .map(m -> new ChannelManager(id, m.managerId(), m.managerName().strip(), m.inQueue()))
                .toList());
        return toDto(channels.get(id));
    }

    private ChannelDto toDto(Channel c) {
        return new ChannelDto(c.getId(), c.getName(), c.getBranchId(), c.isAutoAssign(), c.isActive(),
                channels.managersOf(c.getId()).stream()
                        .map(m -> new MemberDto(m.getManagerId(), m.getManagerName(), m.isInQueue())).toList());
    }

    public record ChannelDto(Long id, String name, Long branchId, boolean autoAssign, boolean active,
            List<MemberDto> managers) {
    }

    public record MemberDto(@NotNull Long managerId, @NotBlank String managerName, boolean inQueue) {
    }

    public record ManagersRequest(boolean autoAssign, @NotNull List<@Valid MemberDto> managers) {
    }
}
