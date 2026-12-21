package edu.platform.core.audit;

import edu.platform.core.auth.Access;
import edu.platform.core.org.OrgScope;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuditLogService {
    record Filter(List<Long> scopeIds, String action, String bizType, String actor,
                  LocalDateTime fromTime, LocalDateTime toTime, int limit, long offset) {}
    public record Page(List<AuditLogEntry> records, long total, int page, int size) {}

    private final AuditLogMapper mapper;
    private final OrgScope scope;

    AuditLogService(AuditLogMapper mapper, OrgScope scope) {
        this.mapper = mapper;
        this.scope = scope;
    }

    @Transactional(readOnly = true)
    Page search(Access actor, int page, int size, String action, String bizType, String actorKeyword,
                LocalDateTime from, LocalDateTime to) {
        scope.requireAdmin(actor);
        if (page < 1 || size < 1 || size > 100) throw bad("页码无效或每页数量须在 1 至 100 之间");
        if (action != null && action.length() > 40 || actorKeyword != null && actorKeyword.length() > 100) {
            throw bad("筛选文字过长");
        }
        if (from != null && to != null && from.isAfter(to)) throw bad("开始时间不能晚于结束时间");
        List<Long> scopeIds = scope.ids(actor);
        Filter filter = new Filter(scopeIds, blankToNull(action), blankToNull(bizType),
                blankToNull(actorKeyword), from, to, size, (long) (page - 1) * size);
        return new Page(mapper.page(filter), mapper.count(filter), page, size);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
