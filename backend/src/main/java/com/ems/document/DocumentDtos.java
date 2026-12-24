package com.ems.document;

import com.ems.document.entity.DocumentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record DocumentTypeResponse(Long id, String code, String name, String description, boolean requiresArchivedEmployee) {
    }

    public record CreateDocumentRequest(
            @NotNull(message = "Le type de document est obligatoire") Long documentTypeId,
            @Size(max = 500, message = "L'objet est trop long (500 caractères max)") String purpose,
            @Size(max = 255, message = "Le destinataire est trop long (255 caractères max)") String addressedTo,
            LocalDate attendanceFrom,
            LocalDate attendanceTo) {
    }

    public record DocumentDecisionRequest(@Size(max = 500, message = "Le commentaire est trop long (500 caractères max)") String comment) {
    }

    public record AdministrativeDocumentResponse(Long id, String referenceNumber, String fileName, Long fileSize, Instant generatedAt) {
    }

    public record DocumentRequestResponse(Long id, Long employeeId, String employeeName, Long documentTypeId, String documentTypeCode,
                                          String documentTypeName, DocumentStatus status, String purpose, String addressedTo,
                                          LocalDate attendanceFrom, LocalDate attendanceTo, Long processedBy, Instant processedAt,
                                          String decisionComment, Instant createdAt, AdministrativeDocumentResponse document) {
    }
}
