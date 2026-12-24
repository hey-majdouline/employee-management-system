package com.ems.employee;

import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.entity.Gender;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class EmployeeDtos {

    private EmployeeDtos() {
    }

    public record EmployeeResponse(Long id, Long userId, String email, String employeeNumber, String firstName, String lastName,
                                   String fullName, LocalDate dateOfBirth, String placeOfBirth, String nationality, Gender gender,
                                   String phone, String personalEmail, String address, String city, String postalCode,
                                   LocalDate hireDate, LocalDate endDate, Long departmentId, String departmentName,
                                   Long positionId, String positionTitle, Long managerId, String managerName,
                                   BigDecimal baseSalary, EmployeeStatus status, Instant archivedAt, Instant createdAt) {
    }

    public record CreateEmployeeRequest(
            @NotBlank(message = "L'e-mail professionnel est obligatoire") @Email(message = "Format d'e-mail invalide") String email,
            @NotBlank(message = "Le rôle est obligatoire") String roleCode,
            @NotBlank(message = "Le prénom est obligatoire") @Size(max = 100) String firstName,
            @NotBlank(message = "Le nom est obligatoire") @Size(max = 100) String lastName,
            LocalDate dateOfBirth,
            @Size(max = 100) String placeOfBirth,
            @Size(max = 60) String nationality,
            Gender gender,
            @Size(max = 30) String phone,
            @Email(message = "Format d'e-mail personnel invalide") @Size(max = 255) String personalEmail,
            @Size(max = 255) String address,
            @Size(max = 100) String city,
            @Size(max = 20) String postalCode,
            @NotNull(message = "La date d'embauche est obligatoire") LocalDate hireDate,
            LocalDate endDate,
            @NotNull(message = "Le département est obligatoire") Long departmentId,
            @NotNull(message = "Le poste est obligatoire") Long positionId,
            Long managerId,
            @DecimalMin(value = "0", message = "Le salaire doit être positif ou nul") BigDecimal baseSalary) {
    }

    public record UpdateEmployeeRequest(
            @NotBlank(message = "Le prénom est obligatoire") @Size(max = 100) String firstName,
            @NotBlank(message = "Le nom est obligatoire") @Size(max = 100) String lastName,
            LocalDate dateOfBirth,
            @Size(max = 100) String placeOfBirth,
            @Size(max = 60) String nationality,
            Gender gender,
            @Size(max = 30) String phone,
            @Email(message = "Format d'e-mail personnel invalide") @Size(max = 255) String personalEmail,
            @Size(max = 255) String address,
            @Size(max = 100) String city,
            @Size(max = 20) String postalCode,
            @NotNull(message = "La date d'embauche est obligatoire") LocalDate hireDate,
            LocalDate endDate,
            @NotNull(message = "Le département est obligatoire") Long departmentId,
            @NotNull(message = "Le poste est obligatoire") Long positionId,
            Long managerId,
            @DecimalMin(value = "0", message = "Le salaire doit être positif ou nul") BigDecimal baseSalary) {
    }

    public record UpdateSelfRequest(
            @Size(max = 30) String phone,
            @Email(message = "Format d'e-mail personnel invalide") @Size(max = 255) String personalEmail,
            @Size(max = 255) String address,
            @Size(max = 100) String city,
            @Size(max = 20) String postalCode,
            LocalDate dateOfBirth,
            @Size(max = 100) String placeOfBirth,
            @Size(max = 60) String nationality,
            Gender gender) {
    }

    public record CreatedEmployeeResponse(EmployeeResponse employee, String temporaryPassword, String message) {
    }
}
