package com.ems.audit;

import java.time.Instant;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditLogResponse(Long id, Long actorUserId, String actorEmail, String action, String entityType,
                                   Long entityId, String oldValue, String newValue, String ipAddress,
                                   String userAgent, Instant createdAt) {
    }
}
