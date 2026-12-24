package com.ems.document.repository;

import com.ems.document.entity.DocumentRequest;
import com.ems.document.entity.DocumentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface DocumentRequestRepository extends JpaRepository<DocumentRequest, Long>, JpaSpecificationExecutor<DocumentRequest> {

    Page<DocumentRequest> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId, Pageable pageable);

    boolean existsByEmployeeIdAndDocumentTypeIdAndStatus(Long employeeId, Long documentTypeId, DocumentStatus status);

    long countByStatus(DocumentStatus status);
}
