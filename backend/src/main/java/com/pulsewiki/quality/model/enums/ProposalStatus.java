package com.pulsewiki.quality.model.enums;

/**
 * Trạng thái vòng đời của {@code change_proposals} (`UC-17`, `AT-06`).
 */
public enum ProposalStatus {
    PENDING,
    APPROVED,
    REJECTED,
    STALE,
    CANCELLED
}
