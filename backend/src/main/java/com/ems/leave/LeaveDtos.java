package com.ems.leave;

import com.ems.leave.entity.LeaveStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class LeaveDtos {

    private LeaveDtos() {
    }

    public record LeaveTypeRequest(
            @NotBlank(message = "Le code est obligatoire") @Size(max = 30) String code,
            @NotBlank(message = "Le nom est obligatoire") @Size(max = 100) String name,
            @Size(max = 500) String description,
            Boolean paid,
            Boolean deductsBalance,
            Boolean requiresJustification,
            @DecimalMin(value = "0", message = "Le droit annuel doit être positif ou nul") BigDecimal defaultAnnualEntitlement,
            Boolean active) {
    }

    public record LeaveTypeResponse(Long id, String code, String name, String description, boolean paid,
                                    boolean deductsBalance, boolean requiresJustification,
                                    BigDecimal defaultAnnualEntitlement, boolean active) {
    }

    public record BalanceResponse(Long id, Long employeeId, String employeeName, Long leaveTypeId, String leaveTypeCode,
                                  String leaveTypeName, int year, BigDecimal entitledDays, BigDecimal carriedOverDays,
                                  BigDecimal usedDays, BigDecimal remainingDays, boolean deductsBalance) {
    }

    public record UpdateBalanceRequest(
            @NotNull(message = "Le droit acquis est obligatoire") @DecimalMin(value = "0", message = "Valeur positive ou nulle attendue") BigDecimal entitledDays,
            @NotNull(message = "Le report est obligatoire") @DecimalMin(value = "0", message = "Valeur positive ou nulle attendue") BigDecimal carriedOverDays,
            @NotBlank(message = "Le motif d'ajustement est obligatoire") @Size(max = 500) String reason) {
    }

    public record CreateLeaveRequest(
            @NotNull(message = "Le type de congé est obligatoire") Long leaveTypeId,
            @NotNull(message = "La date de début est obligatoire") LocalDate startDate,
            @NotNull(message = "La date de fin est obligatoire") LocalDate endDate,
            @Size(max = 500, message = "Le motif est trop long (500 caractères max)") String reason) {
    }

    public record DecisionRequest(
            @NotNull(message = "La décision est obligatoire") Boolean approved,
            @Size(max = 500, message = "Le commentaire est trop long (500 caractères max)") String comment) {
    }

    public record CancelLeaveRequest(
            @Size(max = 500, message = "Le motif est trop long (500 caractères max)") String reason) {
    }

    public record LeaveRequestResponse(Long id, Long employeeId, String employeeName, Long leaveTypeId, String leaveTypeCode,
                                       String leaveTypeName, LocalDate startDate, LocalDate endDate, BigDecimal workingDays,
                                       String reason, LeaveStatus status, Long managerId, String managerName,
                                       Long managerReviewedBy, String managerComment, Instant managerReviewedAt,
                                       Long hrReviewedBy, String hrComment, Instant hrReviewedAt, Long cancelledBy,
                                       Instant cancelledAt, String cancellationReason, Instant createdAt, Long version) {
    }

    public record LeaveHistoryResponse(Long id, String action, LeaveStatus fromStatus, LeaveStatus toStatus,
                                       Long actorUserId, String actorEmail, String comment, Instant createdAt) {
    }
}
