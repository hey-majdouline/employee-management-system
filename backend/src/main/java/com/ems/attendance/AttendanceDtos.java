package com.ems.attendance;

import com.ems.attendance.entity.AbsenceJustificationStatus;
import com.ems.attendance.entity.AbsenceSource;
import com.ems.attendance.entity.AbsenceType;
import com.ems.attendance.entity.AttendanceStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;

public final class AttendanceDtos {

    private AttendanceDtos() {
    }

    public record AttendanceResponse(Long id, Long employeeId, String employeeName, LocalDate workDate, Instant checkInAt,
                                     Instant checkOutAt, AttendanceStatus status, int lateMinutes, int earlyLeaveMinutes,
                                     Integer workedMinutes, boolean corrected) {
    }

    public record CorrectionRequest(Instant checkInAt, Instant checkOutAt,
                                    @NotBlank(message = "Le motif de correction est obligatoire") @Size(max = 500) String reason) {
    }

    public record CorrectionResponse(Long id, Long attendanceId, Long correctedBy, String correctedByEmail,
                                     Instant oldCheckInAt, Instant oldCheckOutAt, Instant newCheckInAt, Instant newCheckOutAt,
                                     String oldStatus, String newStatus, String reason, Instant createdAt) {
    }

    public record AbsenceRequest(
            Long employeeId,
            @NotNull(message = "La date de début est obligatoire") LocalDate startDate,
            @NotNull(message = "La date de fin est obligatoire") LocalDate endDate,
            @NotNull(message = "Le type d'absence est obligatoire") AbsenceType type,
            @NotBlank(message = "Le motif est obligatoire") @Size(max = 500) String reason) {
    }

    public record AbsenceResponse(Long id, Long employeeId, String employeeName, LocalDate startDate, LocalDate endDate,
                                  AbsenceType type, AbsenceSource source, String reason, Long recordedBy, Instant createdAt,
                                  AbsenceJustificationStatus justificationStatus, String justificationReason,
                                  Instant justificationSubmittedAt, Long justificationReviewedBy, Instant justificationReviewedAt,
                                  String justificationReviewComment, String justificationAttachmentName,
                                  String justificationAttachmentType, Long justificationAttachmentSize) {
    }

    public record JustificationRequest(
            @NotBlank(message = "Le motif de justification est obligatoire") @Size(max = 500) String reason) {
    }

    public record JustificationReviewRequest(@Size(max = 500) String comment) {
    }
}
