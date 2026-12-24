package com.ems.document.repository;

import com.ems.document.entity.AdministrativeDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AdministrativeDocumentRepository extends JpaRepository<AdministrativeDocument, Long> {

    Optional<AdministrativeDocument> findByDocumentRequestId(Long documentRequestId);

    List<AdministrativeDocument> findByDocumentRequestIdIn(Collection<Long> documentRequestIds);

    boolean existsByReferenceNumber(String referenceNumber);

    long countByReferenceNumberStartingWith(String prefix);
}
