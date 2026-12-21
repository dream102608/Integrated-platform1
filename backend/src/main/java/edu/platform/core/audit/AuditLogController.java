package edu.platform.core.audit;

import edu.platform.core.auth.Access;
import edu.platform.core.web.ApiResult;
import java.time.LocalDateTime;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuditLogController {
    private final AuditLogService service;

    AuditLogController(AuditLogService service) { this.service = service; }

    @GetMapping("/api/audit-logs")
    ApiResult<AuditLogService.Page> search(@RequestAttribute(Access.ATTRIBUTE) Access actor,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size,
                                           @RequestParam(required = false) String action,
                                           @RequestParam(required = false) String bizType,
                                           @RequestParam(required = false) String actorKeyword,
                                           @RequestParam(required = false) LocalDateTime from,
                                           @RequestParam(required = false) LocalDateTime to) {
        return ApiResult.ok(service.search(actor, page, size, action, bizType, actorKeyword, from, to));
    }
}
