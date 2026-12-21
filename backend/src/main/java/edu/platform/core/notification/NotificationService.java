package edu.platform.core.notification;

import edu.platform.core.auth.Access;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class NotificationService {
    public record Inbox(List<NotificationMapper.Item> records, long unreadCount) {}
    private final NotificationMapper mapper;

    NotificationService(NotificationMapper mapper) { this.mapper = mapper; }

    public void send(long userId, String category, String title, String message, String bizType, Long bizId) {
        if (userId <= 0 || title == null || title.isBlank() || message == null || message.isBlank()) return;
        String safeTitle = title.strip();
        String safeMessage = message.strip();
        if (safeTitle.length() > 120) safeTitle = safeTitle.substring(0, 120);
        if (safeMessage.length() > 500) safeMessage = safeMessage.substring(0, 500);
        mapper.insert(userId, category, safeTitle, safeMessage, bizType, bizId);
    }

    @Transactional(readOnly = true)
    public Inbox inbox(Access actor) {
        return new Inbox(mapper.list(actor.userId()), mapper.unread(actor.userId()));
    }

    public void read(Access actor, long id) {
        if (mapper.read(id, actor.userId()) == 1) return;
        var existing = mapper.owned(id, actor.userId());
        if (existing == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "消息不存在");
        throw new ResponseStatusException(HttpStatus.CONFLICT, "消息已读");
    }

    public void readAll(Access actor) { mapper.readAll(actor.userId()); }
}
