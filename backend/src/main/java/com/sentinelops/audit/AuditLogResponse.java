package com.sentinelops.audit;

import java.time.Instant;

/**
 * Public API DTO representing an immutable audit trail entry.
 */
public record AuditLogResponse(
        Long id,
        Instant eventTime,
        Long actorUserId,
        String actorUsername,
        String action,
        String resourceType,
        String resourceId,
        AuditOutcome outcome,
        String correlationId,
        String sourceIp,
        String detailsJson) {

    public static AuditLogResponse from(AuditLog entity) {
        return new AuditLogResponse(
                entity.getId(),
                entity.getEventTime(),
                entity.getActorUserId(),
                entity.getActorUsername(),
                entity.getAction(),
                entity.getResourceType(),
                entity.getResourceId(),
                entity.getOutcome(),
                entity.getCorrelationId(),
                entity.getSourceIp(),
                entity.getDetailsJson());
    }
}
