package io.github.samitovaekaterina.ilp.reference.service;

import io.github.samitovaekaterina.ilp.reference.repository.CefrLevelRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The levels of language proficiency, read only. */
@Service
@Transactional(readOnly = true)
public class CefrLevelService {

    private final CefrLevelRepository cefrLevelRepository;

    public CefrLevelService(CefrLevelRepository cefrLevelRepository) {
        this.cefrLevelRepository = cefrLevelRepository;
    }

    public List<CefrLevelInfo> findAll() {
        return cefrLevelRepository.findAllByOrderBySortOrderAsc().stream()
                .map(level -> new CefrLevelInfo(level.getId(), level.getName()))
                .toList();
    }
}
