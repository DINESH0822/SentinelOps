package com.sentinelops.audit;

/**
 * Outcome status recorded on immutable audit trail rows.
 */
public enum AuditOutcome {
    SUCCESS,
    FAILURE,
    DENIED
}
