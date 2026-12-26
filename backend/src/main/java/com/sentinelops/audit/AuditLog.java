package com.sentinelops.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Immutable audit record mapped to AUDIT_LOGS.
 * Sensitive credentials and tokens must never be stored in audit details.
 */
@Entity
@Table(name = "AUDIT_LOGS")
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private Long id;

    @Column(name = "EVENT_TIME", nullable = false, updatable = false)
    private Instant eventTime;

    @Column(name = "ACTOR_USER_ID", updatable = false)
    private Long actorUserId;

    @Column(name = "ACTOR_USERNAME", length = 64, updatable = false)
    private String actorUsername;

    @Column(name = "ACTION", nullable = false, length = 80, updatable = false)
    private String action;

    @Column(name = "RESOURCE_TYPE", nullable = false, length = 64, updatable = false)
    private String resourceType;

    @Column(name = "RESOURCE_ID", length = 128, updatable = false)
    private String resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "OUTCOME", nullable = false, length = 24, updatable = false)
    private AuditOutcome outcome;

    @Column(name = "CORRELATION_ID", length = 64, updatable = false)
    private String correlationId;

    @Column(name = "SOURCE_IP", length = 64, updatable = false)
    private String sourceIp;

    @Lob
    @Column(name = "DETAILS_JSON", updatable = false)
    private String detailsJson;

    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLog() {}

    public AuditLog(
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
        this.eventTime = eventTime != null ? eventTime : Instant.now();
        this.actorUserId = actorUserId;
        this.actorUsername = actorUsername;
        this.action = Objects.requireNonNull(action, "action must not be null");
        this.resourceType = Objects.requireNonNull(resourceType, "resourceType must not be null");
        this.resourceId = resourceId;
        this.outcome = Objects.requireNonNull(outcome, "outcome must not be null");
        this.correlationId = correlationId;
        this.sourceIp = sourceIp;
        this.detailsJson = detailsJson;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (eventTime == null) {
            eventTime = now;
        }
        if (createdAt == null) {
            createdAt = now;
        }
    }

    public Long getId() {
        return id;
    }

    public Instant getEventTime() {
        return eventTime;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public String getActorUsername() {
        return actorUsername;
    }

    public String getAction() {
        return action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public AuditOutcome getOutcome() {
        return outcome;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getSourceIp() {
        return sourceIp;
    }

    public String getDetailsJson() {
        return detailsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
