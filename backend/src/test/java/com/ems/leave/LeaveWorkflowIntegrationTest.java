package com.ems.leave;

import com.ems.common.exception.ApiException;
import com.ems.employee.TeamAccessService;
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
import java.util.List;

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
    @Autowired
    private TeamAccessService teamAccessService;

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

    @Test
    @DisplayName("demande d'un responsable RH : routée directement à l'administrateur, qui l'approuve")
    void hrLeaveRequestIsRoutedToAdminAndApproved() {
        LocalDate day = LocalDate.of(2027, 6, 14);
        authenticateAs("rh@ems.local");
        Employee hrEmployee = employeeOf("rh@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        int year = day.getYear();
        leaveService.initializeBalances(hrEmployee.getId(), year);
        BigDecimal usedBefore = balanceOf(hrEmployee.getId(), annual.getId(), year).getUsedDays();

        LeaveDtos.LeaveRequestResponse created = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé d'une responsable RH"));
        assertThat(created.status()).isEqualTo(LeaveStatus.PENDING_HR);
        assertThat(created.managerId()).isNull();
        assertThat(created.workingDays()).isEqualByComparingTo("1");

        // Le manager hiérarchique du RH (DG) n'a pas à intervenir.
        authenticateAs("dg@ems.local");
        assertThatThrownBy(() -> leaveService.managerDecision(created.id(), new LeaveDtos.DecisionRequest(true, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(409);

        // La RH ne peut pas valider sa propre demande.
        authenticateAs("rh@ems.local");
        assertThatThrownBy(() -> leaveService.hrDecision(created.id(), new LeaveDtos.DecisionRequest(true, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);

        // L'administrateur voit la demande, son historique, et peut l'approuver.
        authenticateAs("admin@ems.local");
        assertThat(leaveService.listAll(LeaveStatus.PENDING_HR, null, 0, 50).content())
                .extracting(LeaveDtos.LeaveRequestResponse::id)
                .contains(created.id());
        assertThat(leaveService.history(created.id())).isNotEmpty();
        LeaveDtos.LeaveRequestResponse approved = leaveService.hrDecision(
                created.id(), new LeaveDtos.DecisionRequest(true, "Validé par l'administrateur"));
        assertThat(approved.status()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(approved.hrReviewedBy()).isNotNull();
        assertThat(balanceOf(hrEmployee.getId(), annual.getId(), year).getUsedDays())
                .isEqualByComparingTo(usedBefore.add(BigDecimal.ONE));
    }

    @Test
    @DisplayName("demande d'un responsable RH : l'administrateur peut la refuser sans débiter le solde")
    void hrLeaveRequestCanBeRejectedByAdmin() {
        LocalDate day = LocalDate.of(2027, 6, 21);
        authenticateAs("rh@ems.local");
        Employee hrEmployee = employeeOf("rh@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        int year = day.getYear();
        leaveService.initializeBalances(hrEmployee.getId(), year);
        BigDecimal usedBefore = balanceOf(hrEmployee.getId(), annual.getId(), year).getUsedDays();

        LeaveDtos.LeaveRequestResponse created = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé refusé"));
        assertThat(created.status()).isEqualTo(LeaveStatus.PENDING_HR);

        authenticateAs("admin@ems.local");
        LeaveDtos.LeaveRequestResponse rejected = leaveService.hrDecision(
                created.id(), new LeaveDtos.DecisionRequest(false, "Période trop chargée"));
        assertThat(rejected.status()).isEqualTo(LeaveStatus.REJECTED_BY_HR);
        assertThat(rejected.hrComment()).isEqualTo("Période trop chargée");
        assertThat(balanceOf(hrEmployee.getId(), annual.getId(), year).getUsedDays())
                .isEqualByComparingTo(usedBefore);
    }

    @Test
    @DisplayName("l'administrateur ne voit et ne valide que les demandes des responsables RH")
    void adminScopeIsLimitedToHrLeaveRequests() {
        LocalDate day = LocalDate.of(2027, 6, 28);
        authenticateAs("employe2@ems.local");
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        LeaveDtos.LeaveRequestResponse created = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé d'un employé"));

        authenticateAs("manager@ems.local");
        leaveService.managerDecision(created.id(), new LeaveDtos.DecisionRequest(true, "Validé par le manager"));
        assertThat(leaveService.get(created.id()).status()).isEqualTo(LeaveStatus.PENDING_HR);

        authenticateAs("admin@ems.local");
        assertThat(leaveService.listAll(LeaveStatus.PENDING_HR, null, 0, 50).content())
                .extracting(LeaveDtos.LeaveRequestResponse::id)
                .doesNotContain(created.id());
        assertThatThrownBy(() -> leaveService.hrDecision(created.id(), new LeaveDtos.DecisionRequest(true, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
        assertThatThrownBy(() -> leaveService.history(created.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus().value())
                .isEqualTo(403);
    }

    @Test
    @DisplayName("plusieurs managers et leurs équipes : chaque manager ne voit que les demandes de son équipe")
    void eachManagerOnlySeesOwnTeam() {
        // Comptes de démonstration des équipes Finance et Commerciale
        assertThat(userRepository.findByEmailIgnoreCase("manager2@ems.local")).isPresent();
        assertThat(userRepository.findByEmailIgnoreCase("manager3@ems.local")).isPresent();
        assertThat(userRepository.findByEmailIgnoreCase("employe9@ems.local")).isPresent();
        Employee leila = employeeOf("employe@ems.local");
        Employee sarra = employeeOf("employe3@ems.local");
        Employee omar = employeeOf("employe5@ems.local");
        Employee nada = employeeOf("employe6@ems.local");

        // Équipe Finance : Sarra, Omar, Nada — pas les employés IT
        Employee financeManager = employeeOf("manager2@ems.local");
        List<Long> financeTeam = teamAccessService.activeTeamIds(financeManager.getId());
        assertThat(financeTeam).containsExactlyInAnyOrder(sarra.getId(), omar.getId(), nada.getId());
        assertThat(financeTeam).doesNotContain(leila.getId());

        // Équipe IT : Leila, Youssef, Mehdi — pas Sarra (rattachée à Finance)
        Employee itManager = employeeOf("manager@ems.local");
        List<Long> itTeam = teamAccessService.activeTeamIds(itManager.getId());
        assertThat(itTeam).hasSize(3).doesNotContain(sarra.getId());

        // Équipe Commerciale : 3 employés
        Employee commercialManager = employeeOf("manager3@ems.local");
        assertThat(teamAccessService.activeTeamIds(commercialManager.getId())).hasSize(3);

        // Demandes de congé : chaque manager ne voit que les demandes de son équipe
        LocalDate day = LocalDate.of(2027, 7, 5);
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        authenticateAs("employe5@ems.local");
        LeaveDtos.LeaveRequestResponse omarRequest = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé Omar"));
        authenticateAs("employe@ems.local");
        LeaveDtos.LeaveRequestResponse leilaRequest = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé Leila"));

        authenticateAs("manager2@ems.local");
        List<Long> financeVisible = leaveService.listTeam(LeaveStatus.PENDING_MANAGER, 0, 50).content().stream()
                .map(LeaveDtos.LeaveRequestResponse::id).toList();
        assertThat(financeVisible).contains(omarRequest.id()).doesNotContain(leilaRequest.id());

        authenticateAs("manager@ems.local");
        List<Long> itVisible = leaveService.listTeam(LeaveStatus.PENDING_MANAGER, 0, 50).content().stream()
                .map(LeaveDtos.LeaveRequestResponse::id).toList();
        assertThat(itVisible).contains(leilaRequest.id()).doesNotContain(omarRequest.id());
    }

    private LeaveBalance balanceOf(Long employeeId, Long leaveTypeId, int year) {
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIdAndYear(employeeId, leaveTypeId, year).orElseThrow();
    }
}
