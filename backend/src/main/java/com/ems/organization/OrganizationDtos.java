package com.ems.organization;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class OrganizationDtos {

    private OrganizationDtos() {
    }

    public record DepartmentRequest(
            @NotBlank(message = "Le code est obligatoire") @Size(max = 20, message = "Code trop long (20 caractères max)") String code,
            @NotBlank(message = "Le nom est obligatoire") @Size(max = 100, message = "Nom trop long (100 caractères max)") String name,
            @Size(max = 500, message = "Description trop longue (500 caractères max)") String description,
            Boolean active) {
    }

    public record DepartmentResponse(Long id, String code, String name, String description, boolean active) {
    }

    public record PositionRequest(
            @NotBlank(message = "Le code est obligatoire") @Size(max = 20, message = "Code trop long (20 caractères max)") String code,
            @NotBlank(message = "L'intitulé est obligatoire") @Size(max = 100, message = "Intitulé trop long (100 caractères max)") String title,
            @Size(max = 500, message = "Description trop longue (500 caractères max)") String description,
            Boolean active) {
    }

    public record PositionResponse(Long id, String code, String title, String description, boolean active) {
    }

    public record HolidayRequest(
            @NotNull(message = "La date est obligatoire") LocalDate date,
            @NotBlank(message = "Le libellé est obligatoire") @Size(max = 100, message = "Libellé trop long (100 caractères max)") String name) {
    }

    public record HolidayResponse(Long id, LocalDate date, String name) {
    }
}
