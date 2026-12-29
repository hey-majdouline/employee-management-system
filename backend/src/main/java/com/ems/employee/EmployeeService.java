package com.ems.employee;

import com.ems.audit.AuditService;
import com.ems.common.PageResponse;
import com.ems.common.exception.ApiException;
import com.ems.employee.EmployeeDtos.CreateEmployeeRequest;
import com.ems.employee.EmployeeDtos.CreatedEmployeeResponse;
import com.ems.employee.EmployeeDtos.EmployeeResponse;
import com.ems.employee.EmployeeDtos.UpdateEmployeeRequest;
import com.ems.employee.EmployeeDtos.UpdateSelfRequest;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.LeaveService;
import com.ems.organization.entity.Department;
import com.ems.organization.entity.Position;
import com.ems.organization.repository.DepartmentRepository;
import com.ems.organization.repository.PositionRepository;
import com.ems.security.CurrentUser;
import com.ems.security.PasswordGenerator;
import com.ems.security.RefreshTokenService;
import com.ems.settings.SettingsService;
import com.ems.user.entity.Role;
import com.ems.user.entity.User;
import com.ems.user.repository.RoleRepository;
import com.ems.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EmployeeService {

    private static final Set<String> ALLOWED_ROLES = Set.of("EMPLOYEE", "MANAGER", "HR_MANAGER");

    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final LeaveService leaveService;
    private final TeamAccessService teamAccessService;
    private final AuditService auditService;
    private final SettingsService settingsService;

    public EmployeeService(EmployeeRepository employeeRepository, UserRepository userRepository, RoleRepository roleRepository,
                           DepartmentRepository departmentRepository, PositionRepository positionRepository,
                           PasswordEncoder passwordEncoder, RefreshTokenService refreshTokenService, LeaveService leaveService,
                           TeamAccessService teamAccessService, AuditService auditService, SettingsService settingsService) {
        this.employeeRepository = employeeRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.leaveService = leaveService;
        this.teamAccessService = teamAccessService;
        this.auditService = auditService;
        this.settingsService = settingsService;
    }

    private boolean canSeeSalary(CurrentUser cu) {
        return "HR_MANAGER".equals(cu.roleCode());
    }

    // =====================================================================
    // Lecture
    // =====================================================================

    @Transactional(readOnly = true)
    public PageResponse<EmployeeResponse> list(String search, Long departmentId, EmployeeStatus status, int page, int size) {
        Specification<Employee> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (search != null && !search.isBlank()) {
                String like = "%" + search.trim().toLowerCase() + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("firstName")), like),
                        cb.like(cb.lower(root.get("lastName")), like),
                        cb.like(cb.lower(root.get("employeeNumber")), like)));
            }
            if (departmentId != null) {
                p.add(cb.equal(root.get("departmentId"), departmentId));
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Page<Employee> result = employeeRepository.findAll(spec, PageRequest.of(page, size, Sort.by("lastName").ascending().and(Sort.by("firstName").ascending())));
        return new PageResponse<>(mapAll(result.getContent()), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public EmployeeResponse get(Long id) {
        CurrentUser cu = CurrentUser.get();
        Employee target = teamAccessService.findEmployee(id);
        boolean allowed = cu.hasPermission("employee:read:all") || target.getUserId().equals(cu.id());
        if (!allowed && cu.hasPermission("employee:read:team")) {
            Employee current = teamAccessService.requireCurrentEmployee();
            allowed = current.getId().equals(target.getManagerId());
        }
        if (!allowed) {
            throw ApiException.forbidden("Vous n'êtes pas autorisé à consulter cet employé");
        }
        return mapAll(List.of(target)).getFirst();
    }

    @Transactional(readOnly = true)
    public EmployeeResponse me() {
        Employee employee = teamAccessService.requireCurrentEmployee();
        return mapAll(List.of(employee)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<EmployeeResponse> team() {
        Employee manager = teamAccessService.requireCurrentEmployee();
        List<Long> ids = teamAccessService.activeTeamIds(manager.getId());
        if (ids.isEmpty()) {
            return List.of();
        }
        return mapAll(employeeRepository.findAllById(ids));
    }

    /** Employés actifs pouvant être choisis comme manager : leur compte doit avoir le rôle MANAGER. */
    @Transactional(readOnly = true)
    public List<EmployeeResponse> managers() {
        List<Long> managerUserIds = userRepository.findByRole_Code("MANAGER").stream().map(User::getId).toList();
        if (managerUserIds.isEmpty()) {
            return List.of();
        }
        List<Employee> managers = employeeRepository.findByStatusAndUserIdIn(EmployeeStatus.ACTIVE, managerUserIds).stream()
                .sorted(java.util.Comparator.comparing(Employee::fullName))
                .toList();
        return mapAll(managers);
    }

    // =====================================================================
    // Écriture (RH)
    // =====================================================================

    @Transactional
    public CreatedEmployeeResponse create(CreateEmployeeRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Un compte utilisateur existe déjà avec cet e-mail");
        }
        if (!ALLOWED_ROLES.contains(request.roleCode())) {
            throw ApiException.badRequest("Rôle non autorisé pour un employé (EMPLOYEE, MANAGER ou HR_MANAGER attendu)");
        }
        if (request.endDate() != null && request.endDate().isBefore(request.hireDate())) {
            throw ApiException.badRequest("La date de fin doit être postérieure ou égale à la date d'embauche");
        }
        validateOrganization(request.departmentId(), request.positionId());
        validateManager(request.managerId(), null);
        validateBirthDate(request.dateOfBirth(), request.hireDate());

        Role role = roleRepository.findByCode(request.roleCode())
                .orElseThrow(() -> ApiException.badRequest("Rôle inconnu : " + request.roleCode()));
        String tempPassword = PasswordGenerator.generate();
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        user.setPasswordHash(passwordEncoder.encode(tempPassword));
        user.setEnabled(true);
        user.setMustChangePassword(true);
        userRepository.save(user);

        Employee employee = new Employee();
        employee.setUserId(user.getId());
        employee.setEmployeeNumber(nextEmployeeNumber());
        apply(employee, request);
        employee.setBaseSalary(request.baseSalary());
        employeeRepository.save(employee);

        int year = request.hireDate().getYear();
        leaveService.initializeBalances(employee.getId(), year);
        int currentYear = LocalDate.now(settingsService.zone()).getYear();
        if (currentYear != year && !request.hireDate().isAfter(LocalDate.now(settingsService.zone()))) {
            leaveService.initializeBalances(employee.getId(), currentYear);
        }
        auditService.log("EMPLOYEE_CREATED", "Employee", employee.getId(), null, toAuditMap(employee));
        return new CreatedEmployeeResponse(mapAll(List.of(employee)).getFirst(), tempPassword,
                "Employé créé. Communiquez le mot de passe temporaire : il devra être changé à la première connexion.");
    }

    @Transactional
    public EmployeeResponse update(Long id, UpdateEmployeeRequest request) {
        Employee employee = teamAccessService.findEmployee(id);
        if (request.endDate() != null && request.endDate().isBefore(request.hireDate())) {
            throw ApiException.badRequest("La date de fin doit être postérieure ou égale à la date d'embauche");
        }
        validateOrganization(request.departmentId(), request.positionId());
        validateManager(request.managerId(), employee.getId());
        validateBirthDate(request.dateOfBirth(), request.hireDate());
        Map<String, Object> old = toAuditMap(employee);
        Long oldManagerId = employee.getManagerId();
        apply(employee, request);
        if (request.baseSalary() != null) {
            employee.setBaseSalary(request.baseSalary());
        }
        employeeRepository.save(employee);
        if (!java.util.Objects.equals(oldManagerId, employee.getManagerId())) {
            leaveService.reassignPendingRequestsOnManagerChange(employee, oldManagerId, employee.getManagerId(), CurrentUser.get().id());
        }
        auditService.log("EMPLOYEE_UPDATED", "Employee", employee.getId(), old, toAuditMap(employee));
        return mapAll(List.of(employee)).getFirst();
    }

    @Transactional
    public EmployeeResponse updateSelf(UpdateSelfRequest request) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        Map<String, Object> old = toSelfAuditMap(employee);
        employee.setPhone(trimToNull(request.phone()));
        employee.setPersonalEmail(trimToNull(request.personalEmail()));
        employee.setAddress(trimToNull(request.address()));
        employee.setCity(trimToNull(request.city()));
        employee.setPostalCode(trimToNull(request.postalCode()));
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setPlaceOfBirth(trimToNull(request.placeOfBirth()));
        employee.setNationality(trimToNull(request.nationality()));
        employee.setGender(request.gender());
        employeeRepository.save(employee);
        auditService.log("EMPLOYEE_SELF_UPDATED", "Employee", employee.getId(), old, toSelfAuditMap(employee));
        return mapAll(List.of(employee)).getFirst();
    }

    @Transactional
    public EmployeeResponse archive(Long id) {
        CurrentUser cu = CurrentUser.get();
        Employee employee = teamAccessService.findEmployee(id);
        if (employee.getStatus() == EmployeeStatus.ARCHIVED) {
            throw ApiException.conflict("Cet employé est déjà archivé");
        }
        List<Long> activeTeam = teamAccessService.activeTeamIds(employee.getId());
        if (!activeTeam.isEmpty()) {
            throw ApiException.conflict("Impossible d'archiver ce manager : " + activeTeam.size()
                    + " membre(s) actif(s) sont rattachés à son équipe. Réaffectez-les d'abord.");
        }
        long pendingApprovals = leaveService.countPendingManagerApprovals(employee.getId());
        if (pendingApprovals > 0) {
            throw ApiException.conflict("Impossible d'archiver ce manager : " + pendingApprovals
                    + " demande(s) de congé attendent encore sa validation.");
        }
        Map<String, Object> old = Map.of("status", employee.getStatus().name(), "endDate", String.valueOf(employee.getEndDate()));
        LocalDate today = LocalDate.now(settingsService.zone());
        employee.setStatus(EmployeeStatus.ARCHIVED);
        employee.setArchivedAt(Instant.now());
        employee.setArchivedBy(cu.id());
        if (employee.getEndDate() == null || employee.getEndDate().isAfter(today)) {
            employee.setEndDate(today);
        }
        employeeRepository.save(employee);
        userRepository.findById(employee.getUserId()).ifPresent(user -> {
            user.setEnabled(false);
            userRepository.save(user);
            refreshTokenService.revokeAllForUser(user.getId());
        });
        auditService.log("EMPLOYEE_ARCHIVED", "Employee", employee.getId(), old,
                Map.of("status", employee.getStatus().name(), "endDate", String.valueOf(employee.getEndDate())));
        return mapAll(List.of(employee)).getFirst();
    }

    @Transactional
    public EmployeeResponse reactivate(Long id) {
        Employee employee = teamAccessService.findEmployee(id);
        if (employee.getStatus() == EmployeeStatus.ACTIVE) {
            throw ApiException.conflict("Cet employé est déjà actif");
        }
        Map<String, Object> old = Map.of("status", employee.getStatus().name(), "endDate", String.valueOf(employee.getEndDate()));
        employee.setStatus(EmployeeStatus.ACTIVE);
        employee.setArchivedAt(null);
        employee.setArchivedBy(null);
        employee.setEndDate(null);
        employeeRepository.save(employee);
        userRepository.findById(employee.getUserId()).ifPresent(user -> {
            user.setEnabled(true);
            userRepository.save(user);
        });
        auditService.log("EMPLOYEE_REACTIVATED", "Employee", employee.getId(), old, Map.of("status", "ACTIVE"));
        return mapAll(List.of(employee)).getFirst();
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private void validateOrganization(Long departmentId, Long positionId) {
        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> ApiException.badRequest("Département introuvable"));
        if (!department.isActive()) {
            throw ApiException.badRequest("Le département sélectionné est inactif");
        }
        Position position = positionRepository.findById(positionId)
                .orElseThrow(() -> ApiException.badRequest("Poste introuvable"));
        if (!position.isActive()) {
            throw ApiException.badRequest("Le poste sélectionné est inactif");
        }
    }

    /**
     * Règles d'affectation d'un manager :
     * 1. le manager doit être un employé actif dont le compte a le rôle MANAGER ;
     * 2. la relation ne doit pas créer de cycle dans l'organigramme (A manager de B et B manager de A).
     */
    private void validateManager(Long managerId, Long employeeId) {
        if (managerId == null) {
            return;
        }
        if (managerId.equals(employeeId)) {
            throw ApiException.badRequest("Un employé ne peut pas être son propre manager");
        }
        Employee manager = employeeRepository.findById(managerId)
                .orElseThrow(() -> ApiException.badRequest("Manager introuvable"));
        if (manager.getStatus() != EmployeeStatus.ACTIVE) {
            throw ApiException.badRequest("Le manager sélectionné est archivé");
        }
        boolean isManagerRole = userRepository.findById(manager.getUserId())
                .map(u -> u.getRole() != null && "MANAGER".equals(u.getRole().getCode()))
                .orElse(false);
        if (!isManagerRole) {
            throw ApiException.badRequest("Le manager sélectionné doit avoir le rôle MANAGER");
        }
        if (employeeId != null) {
            Set<Long> visited = new HashSet<>();
            visited.add(manager.getId());
            Long currentId = manager.getManagerId();
            while (currentId != null && visited.add(currentId)) {
                if (currentId.equals(employeeId)) {
                    throw ApiException.badRequest("Relation circulaire interdite : cet employé est déjà manager (direct ou indirect) du manager sélectionné");
                }
                currentId = employeeRepository.findById(currentId).map(Employee::getManagerId).orElse(null);
            }
        }
    }

    private void validateBirthDate(LocalDate birthDate, LocalDate hireDate) {
        if (birthDate != null && !birthDate.isBefore(hireDate)) {
            throw ApiException.badRequest("La date de naissance doit être antérieure à la date d'embauche");
        }
    }

    private String nextEmployeeNumber() {
        Long lastId = employeeRepository.findFirstByOrderByIdDesc().map(Employee::getId).orElse(0L);
        long next = lastId + 1;
        String number = String.format("EMP-%04d", next);
        while (employeeRepository.existsByEmployeeNumber(number)) {
            next++;
            number = String.format("EMP-%04d", next);
        }
        return number;
    }

    private void apply(Employee employee, CreateEmployeeRequest r) {
        employee.setFirstName(r.firstName().trim());
        employee.setLastName(r.lastName().trim());
        employee.setDateOfBirth(r.dateOfBirth());
        employee.setPlaceOfBirth(trimToNull(r.placeOfBirth()));
        employee.setNationality(trimToNull(r.nationality()));
        employee.setGender(r.gender());
        employee.setPhone(trimToNull(r.phone()));
        employee.setPersonalEmail(trimToNull(r.personalEmail()));
        employee.setAddress(trimToNull(r.address()));
        employee.setCity(trimToNull(r.city()));
        employee.setPostalCode(trimToNull(r.postalCode()));
        employee.setHireDate(r.hireDate());
        employee.setEndDate(r.endDate());
        employee.setDepartmentId(r.departmentId());
        employee.setPositionId(r.positionId());
        employee.setManagerId(r.managerId());
    }

    private void apply(Employee employee, UpdateEmployeeRequest r) {
        employee.setFirstName(r.firstName().trim());
        employee.setLastName(r.lastName().trim());
        employee.setDateOfBirth(r.dateOfBirth());
        employee.setPlaceOfBirth(trimToNull(r.placeOfBirth()));
        employee.setNationality(trimToNull(r.nationality()));
        employee.setGender(r.gender());
        employee.setPhone(trimToNull(r.phone()));
        employee.setPersonalEmail(trimToNull(r.personalEmail()));
        employee.setAddress(trimToNull(r.address()));
        employee.setCity(trimToNull(r.city()));
        employee.setPostalCode(trimToNull(r.postalCode()));
        employee.setHireDate(r.hireDate());
        employee.setEndDate(r.endDate());
        employee.setDepartmentId(r.departmentId());
        employee.setPositionId(r.positionId());
        employee.setManagerId(r.managerId());
    }

    private List<EmployeeResponse> mapAll(List<Employee> employees) {
        if (employees.isEmpty()) {
            return List.of();
        }
        CurrentUser cu = CurrentUser.get();
        boolean salaryVisible = canSeeSalary(cu);
        Set<Long> departmentIds = employees.stream().map(Employee::getDepartmentId).collect(Collectors.toSet());
        Set<Long> positionIds = employees.stream().map(Employee::getPositionId).collect(Collectors.toSet());
        Set<Long> managerIds = employees.stream().map(Employee::getManagerId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> userIds = employees.stream().map(Employee::getUserId).collect(Collectors.toSet());
        Map<Long, String> departments = departmentRepository.findAllById(departmentIds).stream().collect(Collectors.toMap(Department::getId, Department::getName));
        Map<Long, String> positions = positionRepository.findAllById(positionIds).stream().collect(Collectors.toMap(Position::getId, Position::getTitle));
        Map<Long, String> managers = employeeRepository.findAllById(managerIds).stream().collect(Collectors.toMap(Employee::getId, Employee::fullName));
        Map<Long, String> emails = userRepository.findAllById(userIds).stream().collect(Collectors.toMap(User::getId, User::getEmail));
        return employees.stream().map(e -> new EmployeeResponse(e.getId(), e.getUserId(), emails.get(e.getUserId()), e.getEmployeeNumber(),
                e.getFirstName(), e.getLastName(), e.fullName(), e.getDateOfBirth(), e.getPlaceOfBirth(), e.getNationality(), e.getGender(),
                e.getPhone(), e.getPersonalEmail(), e.getAddress(), e.getCity(), e.getPostalCode(), e.getHireDate(), e.getEndDate(),
                e.getDepartmentId(), departments.getOrDefault(e.getDepartmentId(), "?"), e.getPositionId(), positions.getOrDefault(e.getPositionId(), "?"),
                e.getManagerId(), e.getManagerId() == null ? null : managers.get(e.getManagerId()),
                salaryVisible ? e.getBaseSalary() : null, e.getStatus(), e.getArchivedAt(), e.getCreatedAt())).toList();
    }

    private Map<String, Object> toAuditMap(Employee e) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("employeeNumber", e.getEmployeeNumber());
        map.put("firstName", e.getFirstName());
        map.put("lastName", e.getLastName());
        map.put("departmentId", e.getDepartmentId());
        map.put("positionId", e.getPositionId());
        map.put("managerId", e.getManagerId());
        map.put("hireDate", e.getHireDate() == null ? null : e.getHireDate().toString());
        map.put("endDate", e.getEndDate() == null ? null : e.getEndDate().toString());
        map.put("baseSalary", e.getBaseSalary() == null ? null : e.getBaseSalary().toPlainString());
        map.put("status", e.getStatus().name());
        return map;
    }

    private static Map<String, Object> toSelfAuditMap(Employee e) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("phone", e.getPhone());
        map.put("personalEmail", e.getPersonalEmail());
        map.put("address", e.getAddress());
        map.put("city", e.getCity());
        map.put("postalCode", e.getPostalCode());
        return map;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
