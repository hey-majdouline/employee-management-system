package com.ems.employee;

import com.ems.common.exception.ApiException;
import com.ems.employee.EmployeeDtos.CreateEmployeeRequest;
import com.ems.employee.EmployeeDtos.CreatedEmployeeResponse;
import com.ems.employee.EmployeeDtos.EmployeeResponse;
import com.ems.employee.EmployeeDtos.UpdateEmployeeRequest;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.LeaveDtos;
import com.ems.leave.LeaveService;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.entity.LeaveType;
import com.ems.leave.repository.LeaveTypeRepository;
import com.ems.security.JwtService;
import com.ems.security.UserPrincipal;
import com.ems.user.UserService;
import com.ems.user.dto.UserDtos.UpdateStatusRequest;
import com.ems.user.dto.UserDtos.UpdateUserRequest;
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

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Règles de gestion de l'organigramme multi-équipes :
 * R1 rôle MANAGER obligatoire pour encadrer, R2 anti-cycle, R3 protection d'un manager
 * qui a encore une équipe ou des validations en attente, R4 réaffectation des demandes
 * de congé en attente lors d'un changement de manager, R5 liste des managers.
 */
@SpringBootTest(properties = {
        "app.bootstrap.demo-data=true",
        "app.jobs.enabled=false"
})
@Transactional
@DisplayName("Organigramme multi-équipes — intégration Spring + PostgreSQL")
class TeamManagementIntegrationTest {

    @Autowired
    private EmployeeService employeeService;
    @Autowired
    private UserService userService;
    @Autowired
    private LeaveService leaveService;
    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private LeaveTypeRepository leaveTypeRepository;
    @Autowired
    private JwtService jwtService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        Long employeeId = employeeRepository.findByUserId(user.getId()).map(Employee::getId).orElse(null);
        String accessToken = jwtService.generateAccessToken(new UserPrincipal(user, employeeId));
        Jwt jwt = jwtService.decoder().decode(accessToken);
        JwtAuthenticationToken authentication = new JwtAuthenticationToken(jwt, List.of(), jwt.getSubject());
        authentication.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private Employee employeeOf(String email) {
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        return employeeRepository.findByUserId(user.getId()).orElseThrow();
    }

    private EmployeeResponse createEmployee(String email, String roleCode, String firstName, String lastName,
                                             Long managerId, Employee model, LocalDate hireDate) {
        CreatedEmployeeResponse created = employeeService.create(new CreateEmployeeRequest(
                email, roleCode, firstName, lastName, null, null, null, null, null, null, null, null, null,
                hireDate, null, model.getDepartmentId(), model.getPositionId(), managerId, null));
        return created.employee();
    }

    private UpdateEmployeeRequest updateRequestOf(Employee e, Long managerId) {
        return new UpdateEmployeeRequest(e.getFirstName(), e.getLastName(), e.getDateOfBirth(), e.getPlaceOfBirth(),
                e.getNationality(), e.getGender(), e.getPhone(), e.getPersonalEmail(), e.getAddress(), e.getCity(),
                e.getPostalCode(), e.getHireDate(), e.getEndDate(), e.getDepartmentId(), e.getPositionId(),
                managerId, e.getBaseSalary());
    }

    private static int statusOf(Throwable ex) {
        return ((ApiException) ex).getStatus().value();
    }

    @Test
    @DisplayName("R1 : un manager doit avoir le rôle MANAGER (un employé ou un RH ne peut pas encadrer)")
    void managerMustHaveManagerRole() {
        authenticateAs("rh@ems.local");
        Employee dg = employeeOf("dg@ems.local");
        Employee leila = employeeOf("employe@ems.local"); // rôle EMPLOYEE
        Employee rh = employeeOf("rh@ems.local"); // rôle HR_MANAGER
        Employee omar = employeeOf("employe5@ems.local");
        LocalDate hireDate = LocalDate.of(2026, 1, 5);

        assertThatThrownBy(() -> createEmployee("nouveau.emp@ems.local", "EMPLOYEE", "Nouveau", "Employé",
                leila.getId(), dg, hireDate))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("rôle MANAGER");
                });
        assertThatThrownBy(() -> createEmployee("nouveau.emp2@ems.local", "EMPLOYEE", "Nouveau", "Employé",
                rh.getId(), dg, hireDate))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("rôle MANAGER");
                });
        assertThatThrownBy(() -> employeeService.update(omar.getId(), updateRequestOf(omar, leila.getId())))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(400));

        // Un employé avec le rôle MANAGER est accepté.
        EmployeeResponse updated = employeeService.update(omar.getId(), updateRequestOf(omar, dg.getId()));
        assertThat(updated.managerId()).isEqualTo(dg.getId());
    }

    @Test
    @DisplayName("R2 : une relation circulaire dans l'organigramme est refusée")
    void cycleInManagerChainIsRejected() {
        authenticateAs("rh@ems.local");
        Employee dg = employeeOf("dg@ems.local");
        Employee karim = employeeOf("manager@ems.local"); // Karim est managé par la DG

        assertThatThrownBy(() -> employeeService.update(dg.getId(), updateRequestOf(dg, karim.getId())))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(400);
                    assertThat(ex.getMessage()).contains("circulaire");
                });
        assertThat(employeeRepository.findById(dg.getId()).orElseThrow().getManagerId()).isNull();

        // Auto-management toujours refusé.
        assertThatThrownBy(() -> employeeService.update(karim.getId(), updateRequestOf(karim, karim.getId())))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(400));
    }

    @Test
    @DisplayName("R3 : un manager avec une équipe active ne peut être archivé, rétrogradé ni désactivé")
    void managerWithActiveTeamIsProtected() {
        authenticateAs("rh@ems.local");
        Employee karim = employeeOf("manager@ems.local");
        assertThatThrownBy(() -> employeeService.archive(karim.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(409);
                    assertThat(ex.getMessage()).contains("membre(s) actif(s)");
                });
        assertThat(employeeRepository.findById(karim.getId()).orElseThrow().getStatus()).isEqualTo(EmployeeStatus.ACTIVE);

        authenticateAs("admin@ems.local");
        User salmaUser = userRepository.findByEmailIgnoreCase("manager2@ems.local").orElseThrow();
        assertThatThrownBy(() -> userService.update(salmaUser.getId(),
                new UpdateUserRequest(salmaUser.getEmail(), "EMPLOYEE")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(409);
                    assertThat(ex.getMessage()).contains("membre(s) actif(s)");
                });
        assertThatThrownBy(() -> userService.updateStatus(salmaUser.getId(), new UpdateStatusRequest(false)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(409));
        assertThat(userRepository.findById(salmaUser.getId()).orElseThrow().getRole().getCode()).isEqualTo("MANAGER");
        assertThat(userRepository.findById(salmaUser.getId()).orElseThrow().isEnabled()).isTrue();

        // Un employé sans équipe ni validation en attente reste archivable.
        Employee omar = employeeOf("employe5@ems.local");
        assertThat(employeeService.archive(omar.getId()).status()).isEqualTo(EmployeeStatus.ARCHIVED);
    }

    @Test
    @DisplayName("R3 : un manager dont une demande attend encore sa validation ne peut pas être archivé")
    void managerWithPendingApprovalCannotBeArchived() {
        authenticateAs("rh@ems.local");
        Employee model = employeeOf("manager@ems.local");
        Employee omar = employeeOf("employe5@ems.local");
        LocalDate hireDate = LocalDate.of(2026, 1, 5);
        EmployeeResponse tempManager = createEmployee("temp.manager@ems.local", "MANAGER", "Temporaire", "Manager",
                employeeOf("dg@ems.local").getId(), model, hireDate);
        employeeService.update(omar.getId(), updateRequestOf(omar, tempManager.id()));

        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        LocalDate day = LocalDate.of(2027, 8, 2); // lundi
        authenticateAs("employe5@ems.local");
        LeaveDtos.LeaveRequestResponse request = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day, day, "Congé en attente"));
        assertThat(request.status()).isEqualTo(LeaveStatus.PENDING_MANAGER);
        assertThat(request.managerId()).isEqualTo(tempManager.id());

        // L'employé est archivé : l'équipe active du manager devient vide, mais sa validation est toujours attendue.
        authenticateAs("rh@ems.local");
        employeeService.archive(omar.getId());
        assertThatThrownBy(() -> employeeService.archive(tempManager.id()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(statusOf(ex)).isEqualTo(409);
                    assertThat(ex.getMessage()).contains("demande(s) de congé");
                });
    }

    @Test
    @DisplayName("R4 : changement de manager → demandes en attente réaffectées au nouveau manager ou routées au RH")
    void pendingLeavesAreReassignedWhenManagerChanges() {
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElseThrow();
        Employee karim = employeeOf("manager@ems.local");
        Employee salma = employeeOf("manager2@ems.local");

        // 1) Nouveau manager : la demande reste PENDING_MANAGER mais passe au nouveau manager.
        authenticateAs("employe2@ems.local");
        Employee youssef = employeeOf("employe2@ems.local");
        LocalDate day1 = LocalDate.of(2027, 7, 12); // lundi
        LeaveDtos.LeaveRequestResponse request1 = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day1, day1, "Congé Youssef"));
        assertThat(request1.managerId()).isEqualTo(karim.getId());

        authenticateAs("rh@ems.local");
        employeeService.update(youssef.getId(), updateRequestOf(youssef, salma.getId()));
        LeaveDtos.LeaveRequestResponse reassigned = leaveService.get(request1.id());
        assertThat(reassigned.status()).isEqualTo(LeaveStatus.PENDING_MANAGER);
        assertThat(reassigned.managerId()).isEqualTo(salma.getId());
        assertThat(reassigned.managerName()).isEqualTo("Salma Idrissi");
        assertThat(leaveService.history(request1.id()))
                .anySatisfy(h -> {
                    assertThat(h.action()).isEqualTo("REASSIGNED");
                    assertThat(h.fromStatus()).isEqualTo(LeaveStatus.PENDING_MANAGER);
                    assertThat(h.toStatus()).isEqualTo(LeaveStatus.PENDING_MANAGER);
                    assertThat(h.comment()).contains("Salma Idrissi");
                    assertThat(h.actorEmail()).isEqualTo("rh@ems.local");
                });
        // L'ancien manager ne peut plus décider de cette demande, le nouveau le peut.
        authenticateAs("manager@ems.local");
        assertThatThrownBy(() -> leaveService.managerDecision(request1.id(), new LeaveDtos.DecisionRequest(true, null)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(403));

        // 2) Plus de manager : la demande est routée vers le service RH (PENDING_HR, sans manager).
        authenticateAs("employe@ems.local");
        Employee leila = employeeOf("employe@ems.local");
        LocalDate day2 = LocalDate.of(2027, 7, 19); // lundi
        LeaveDtos.LeaveRequestResponse request2 = leaveService.submit(
                new LeaveDtos.CreateLeaveRequest(annual.getId(), day2, day2, "Congé Leila"));
        assertThat(request2.managerId()).isEqualTo(karim.getId());

        authenticateAs("rh@ems.local");
        employeeService.update(leila.getId(), updateRequestOf(leila, null));
        LeaveDtos.LeaveRequestResponse routedToHr = leaveService.get(request2.id());
        assertThat(routedToHr.status()).isEqualTo(LeaveStatus.PENDING_HR);
        assertThat(routedToHr.managerId()).isNull();
        assertThat(leaveService.history(request2.id()))
                .anySatisfy(h -> {
                    assertThat(h.action()).isEqualTo("REASSIGNED");
                    assertThat(h.toStatus()).isEqualTo(LeaveStatus.PENDING_HR);
                    assertThat(h.comment()).contains("service RH");
                });
        // Le RH peut désormais valider la demande.
        LeaveDtos.LeaveRequestResponse approved = leaveService.hrDecision(
                request2.id(), new LeaveDtos.DecisionRequest(true, "Validé par les RH"));
        assertThat(approved.status()).isEqualTo(LeaveStatus.APPROVED);
    }

    @Test
    @DisplayName("R5 : la liste des managers ne contient que les employés actifs ayant le rôle MANAGER")
    void managersListOnlyContainsActiveManagerRoleEmployees() {
        authenticateAs("rh@ems.local");
        List<EmployeeResponse> managers = employeeService.managers();
        assertThat(managers).extracting(EmployeeResponse::email)
                .containsExactlyInAnyOrder("dg@ems.local", "manager@ems.local", "manager2@ems.local", "manager3@ems.local");
        assertThat(managers).allMatch(m -> m.status() == EmployeeStatus.ACTIVE);
        assertThat(managers).extracting(EmployeeResponse::email)
                .doesNotContain("rh@ems.local", "employe@ems.local", "employe2@ems.local");
    }
}
