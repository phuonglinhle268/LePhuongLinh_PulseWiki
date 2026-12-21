package com.pulsewiki.quality.service;

import com.pulsewiki.quality.model.enums.ProposalStatus;
import com.pulsewiki.quality.repository.ChangeProposalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Helper lưu trạng thái {@code STALE} trong một transaction riêng ({@code REQUIRES_NEW})
 * để trạng thái {@code STALE} vẫn được lưu bền vững ngay cả khi luồng duyệt ném HTTP {@code 409 Conflict} (`AT-06`).
 */
@Service
public class ProposalStateTxService {

    private final ChangeProposalRepository changeProposalRepository;

    public ProposalStateTxService(ChangeProposalRepository changeProposalRepository) {
        this.changeProposalRepository = changeProposalRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markStale(UUID proposalId) {
        changeProposalRepository.findById(proposalId).ifPresent(proposal -> {
            if (proposal.getStatus() == ProposalStatus.PENDING) {
                proposal.setStatus(ProposalStatus.STALE);
                changeProposalRepository.save(proposal);
            }
        });
    }
}
