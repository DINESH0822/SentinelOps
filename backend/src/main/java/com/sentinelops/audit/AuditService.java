package com.sentinelops.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sentinelops.shared.observability.CorrelationIdFilter;
import com.sentinelops.shared.response.PagedResponse;
import com.sentinelops.shared.security.SensitiveDataRedactor;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persists redacted audit records in isolated transactions and serves paginated filtered queries.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * Records an audit event in an independent REQUIRES_NEW transaction so failed security operations remain logged.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEvent(
            Long actorUserId,
            String actorUsername,
            String action,
            String resourceType,
            String resourceId,
            AuditOutcome outcome,
            String sourceIp,
            Map<String, ?> details) {
        String correlationId = CorrelationIdFilter.currentOrGenerated();
        String detailsJson = serializeRedactedDetails(details);
        AuditLog entry = new AuditLog(
                Instant.now(),
                actorUserId,
                normalizeBounded(actorUsername, 64),
                normalizeBounded(action, 80),
                normalizeBounded(resourceType, 64),
                normalizeBounded(resourceId, 128),
                outcome,
                normalizeBounded(correlationId, 64),
                normalizeBounded(sourceIp, 64),
                detailsJson);
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> search(
            String action,
            AuditOutcome outcome,
            String actorUsername,
            String correlationId,
            Instant from,
            Instant to,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
        Pageable pageable = PageRequest.of(
                safePage,
                safeSize,
                Sort.by(Sort.Order.desc("eventTime"), Sort.Order.desc("id")));

        Specification<AuditLog> spec = buildSpecification(action, outcome, actorUsername, correlationId, from, to);
        Page<AuditLog> results = auditLogRepository.findAll(spec, pageable);
        return PagedResponse.from(results, AuditLogResponse::from);
    }

    private Specification<AuditLog> buildSpecification(
            String action,
            AuditOutcome outcome,
            String actorUsername,
            String correlationId,
            Instant from,
            Instant to) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase(Locale.ROOT)));
            }
            if (outcome != null) {
                predicates.add(cb.equal(root.get("outcome"), outcome));
            }
            if (actorUsername != null && !actorUsername.isBlank()) {
                predicates.add(cb.equal(
                        cb.lower(root.get("actorUsername")),
                        actorUsername.trim().toLowerCase(Locale.ROOT)));
            }
            if (correlationId != null && !correlationId.isBlank()) {
                predicates.add(cb.equal(root.get("correlationId"), correlationId.trim()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("eventTime"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("eventTime"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private String serializeRedactedDetails(Map<String, ?> details) {
        Map<String, Object> sanitized = SensitiveDataRedactor.sanitizeMap(details);
        if (sanitized.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize audit details safely", ex);
            return "{\"serializationError\":true}";
        }
    }

    private static String normalizeBounded(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("[\\r\\n]+", " ").trim();
        return cleaned.length() > maxLength ? cleaned.substring(0, maxLength) : cleaned;
    }
}
