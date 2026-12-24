package com.ems.leave;

import com.ems.common.exception.ApiException;
import com.ems.employee.entity.Employee;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.entity.LeaveBalance;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.entity.LeaveType;
import com.ems.leave.repository.LeaveBalanceRepository;
import com.ems.leave.repository.LeaveTypeRepository;
import com.ems.security.JwtService;
import com.ems.security.UserPrincipal;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test d'intégration de bout en bout du workflow de congé, exécuté sur un PostgreSQL réel
 * (base locale portable en développement, service PostgreSQL en CI). Chaque test est annulé
 * par rollback et s'exécute réellement avec le contexte Spring complet (Security, JPA, Flyway).
 */
@SpringBootTest(properties = {
        "app.bootstrap.demo-data=true",
        "app.jobs.enabled=false"
})
@Transactional
@DisplayName("Workflow de congé — intégration Spring + PostgreSQL")
class LeaveWorkflowIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 6, 7);

    @Autowired
    private LeaveService leaveService;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private LeaveTypeRepository leaveTypeRepository;
    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        Long employeeId = employeeRepository.findByUserId(user.getId()).map(Employee::getId).orElse(null);
        String accessToken = jwtService.generateAccessToken(new UserPrincipal(user, employeeId));
        Jwt jwt = jwtService.decoder().decode(accessToken);
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt, java.util.List.of(), jwt.getSubject());
        authentication.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private Employee employeeOf(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return employeeRepository.findByUserId(user.getId()).orElseThrow();
    }

    @Test
    @DisplayName("soumission → validation manager → approbation RH (débit) → annulation (remboursement)")
    void fullLeaveWorkflowDebitsAndRefundsBalance() {
        authenticateAs("employe2@ems.local");
        Employee employee = employeeOf("employe2@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        int year = MONDAY.getYear();
        leaveService.initializeBalances(employee.getId(), year);
        BigDecimal usedBefore = balanceOf(employee.getId(), annual.getId(), year).getUsedDays();

        LeaveDtos.LeaveRequestResponse created = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), MONDAY, MONDAY.plusDays(1), "Test d'intégration"));
        assertThat(created.status()).isEqualTo(LeaveStatus.PENDING_MANAGER);
        assertThat(created.workingDays()).isEqualByComparingTo("2");
        assertThat(created.managerId()).isNotNull();

        // Un employé ne peut pas valider une demande à la place du manager.
        assertThatThrownBy(() -> leaveService.managerDecision(created.id(), new LeaveDtos.DecisionRequest(true, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);

        authenticateAs("manager@ems.local");
        LeaveDtos.LeaveRequestResponse afterManager = leaveService.managerDecision(
                created.id(), new LeaveDtos.DecisionRequest(true, "Validé par le manager"));
        assertThat(afterManager.status()).isEqualTo(LeaveStatus.PENDING_HR);
        assertThat(afterManager.managerReviewedBy()).isNotNull();

        authenticateAs("rh@ems.local");
        LeaveDtos.LeaveRequestResponse afterHr = leaveService.hrDecision(
                created.id(), new LeaveDtos.DecisionRequest(true, "Validé par les RH"));
        assertThat(afterHr.status()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(afterHr.hrReviewedBy()).isNotNull();
        assertThat(balanceOf(employee.getId(), annual.getId(), year).getUsedDays())
                .isEqualByComparingTo(usedBefore.add(new BigDecimal("2")));

        authenticateAs("employe2@ems.local");
        LeaveDtos.LeaveRequestResponse cancelled = leaveService.cancel(
                created.id(), new LeaveDtos.CancelLeaveRequest("Changement de programme"));
        assertThat(cancelled.status()).isEqualTo(LeaveStatus.CANCELLED);
        assertThat(balanceOf(employee.getId(), annual.getId(), year).getUsedDays())
                .isEqualByComparingTo(usedBefore);

        authenticateAs("rh@ems.local");
        assertThat(leaveService.history(created.id())).hasSize(4);
    }

    @Test
    @DisplayName("refuse une demande chevauchante (409) et un solde insuffisant (422)")
    void rejectsOverlappingAndInsufficientBalance() {
        authenticateAs("employe2@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        leaveService.submit(new LeaveDtos.CreateLeaveRequest(annual.getId(), MONDAY, MONDAY, "Premier congé"));

        assertThatThrownBy(() -> leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), MONDAY, MONDAY.plusDays(2), "Chevauchement")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(409);

        LocalDate farStart = LocalDate.of(2027, 9, 1);
        assertThatThrownBy(() -> leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), farStart, farStart.plusDays(120), "Beaucoup trop long")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(422);
    }

    @Test
    @DisplayName("un employé ne peut pas annuler le congé d'un autre employé (403)")
    void cannotCancelAnotherEmployeesLeave() {
        authenticateAs("employe2@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        LeaveDtos.LeaveRequestResponse created = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), MONDAY, MONDAY, "Congé personnel"));

        authenticateAs("employe3@ems.local");
        assertThatThrownBy(() -> leaveService.cancel(created.id(), new LeaveDtos.CancelLeaveRequest("Pas à moi")))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    private LeaveBalance balanceOf(Long employeeId, Long leaveTypeId, int year) {
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIdAndYear(employeeId, leaveTypeId, year).orElseThrow();
    }
}
