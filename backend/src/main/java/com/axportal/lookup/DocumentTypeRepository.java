package com.axportal.lookup;

import com.axportal.lookup.domain.DocumentType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentTypeRepository extends JpaRepository<DocumentType, Long> {

    List<DocumentType> findByBusinessIdOrderByDisplayOrderAscIdAsc(Long businessId);

    List<DocumentType> findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(Long businessId, boolean active);
}