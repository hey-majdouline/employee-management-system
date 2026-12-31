package com.ems.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "absences")
@Getter
@Setter
@NoArgsConstructor
public class Absence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AbsenceType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AbsenceSource source;

    @Column(length = 500)
    private String reason;

    @Column(name = "recorded_by")
    private Long recordedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "justification_status", length = 20)
    private AbsenceJustificationStatus justificationStatus;

    @Column(name = "justification_reason", length = 500)
    private String justificationReason;

    @Column(name = "justification_submitted_at")
    private Instant justificationSubmittedAt;

    @Column(name = "justification_reviewed_by")
    private Long justificationReviewedBy;

    @Column(name = "justification_reviewed_at")
    private Instant justificationReviewedAt;

    @Column(name = "justification_review_comment", length = 500)
    private String justificationReviewComment;

    @Column(name = "justification_attachment_key", length = 500)
    private String justificationAttachmentKey;

    @Column(name = "justification_attachment_name", length = 255)
    private String justificationAttachmentName;

    @Column(name = "justification_attachment_type", length = 100)
    private String justificationAttachmentType;

    @Column(name = "justification_attachment_size")
    private Long justificationAttachmentSize;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
