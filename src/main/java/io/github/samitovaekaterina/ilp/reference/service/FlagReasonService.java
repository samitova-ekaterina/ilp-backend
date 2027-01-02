package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.model.FlagReason;
import io.github.samitovaekaterina.ilp.reference.repository.FlagReasonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The reasons of flags, read only. */
@Service
@Transactional(readOnly = true)
public class FlagReasonService {

    private final FlagReasonRepository reasons;

    public FlagReasonService(FlagReasonRepository reasons) {
        this.reasons = reasons;
    }

    /** Gives the code of a reason by the number of its row. A missing one is a fault of the catalogue. */
    public String codeOf(Long id) {
        return reasons.findById(id)
                .map(FlagReason::getCode)
                .orElseThrow(() -> new IllegalStateException("The catalogue has no reason of flags " + id));
    }

    /** Gives the number of the row of a reason by its code. A missing one is a fault of the catalogue. */
    public Long idOf(String code) {
        return reasons.findByCode(code)
                .map(FlagReason::getId)
                .orElseThrow(() -> new IllegalStateException("The catalogue has no reason of flags " + code));
    }
}
