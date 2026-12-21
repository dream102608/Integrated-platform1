package edu.platform.core.audit;

import java.time.LocalDateTime;

public record AuditLogEntry(long id, long actorUserId, String actorName, String actorUsername,
                            String action, String bizType, long bizId, LocalDateTime createdAt) {}
