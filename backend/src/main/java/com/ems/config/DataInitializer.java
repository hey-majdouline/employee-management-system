package com.ems.config;

import com.ems.attendance.entity.Absence;
import com.ems.attendance.entity.AbsenceSource;
import com.ems.attendance.entity.AbsenceType;
import com.ems.attendance.entity.AttendanceRecord;
import com.ems.attendance.entity.AttendanceStatus;
import com.ems.attendance.repository.AbsenceRepository;
import com.ems.attendance.repository.AttendanceRecordRepository;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.entity.Gender;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.LeaveService;
import com.ems.leave.WorkingDayCalculator;
import com.ems.leave.entity.LeaveAction;
import com.ems.leave.entity.LeaveRequest;
import com.ems.leave.entity.LeaveRequestHistory;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.entity.LeaveType;
import com.ems.leave.repository.LeaveRequestHistoryRepository;
import com.ems.leave.repository.LeaveRequestRepository;
import com.ems.leave.repository.LeaveTypeRepository;
import com.ems.organization.entity.Department;
import com.ems.organization.entity.Position;
import com.ems.organization.entity.PublicHoliday;
import com.ems.organization.repository.DepartmentRepository;
import com.ems.organization.repository.PositionRepository;
import com.ems.organization.repository.PublicHolidayRepository;
import com.ems.settings.SettingsService;
import com.ems.user.entity.Role;
import com.ems.user.entity.User;
import com.ems.user.repository.RoleRepository;
import com.ems.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Initialisation au démarrage :
 *  1. compte administrateur initial (si aucun ADMIN n'existe) à partir de EMS_ADMIN_EMAIL / EMS_ADMIN_PASSWORD ;
 *  2. jeu de démonstration (profil dev / EMS_DEMO_DATA=true) : départements, postes, jours fériés d'exemple,
 *     comptes de démonstration (mot de passe Demo@123456, changement non imposé).
 */
@Component
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private static final String DEMO_PASSWORD = "Demo@123456";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final PublicHolidayRepository holidayRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveRequestHistoryRepository historyRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AbsenceRepository absenceRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final SettingsService settingsService;
    private final LeaveService leaveService;
    private final WorkingDayCalculator workingDayCalculator;

    public DataInitializer(UserRepository userRepository, RoleRepository roleRepository, EmployeeRepository employeeRepository,
                           DepartmentRepository departmentRepository, PositionRepository positionRepository,
                           PublicHolidayRepository holidayRepository, LeaveTypeRepository leaveTypeRepository,
                           LeaveRequestRepository leaveRequestRepository, LeaveRequestHistoryRepository historyRepository,
                           AttendanceRecordRepository attendanceRecordRepository, AbsenceRepository absenceRepository,
                           PasswordEncoder passwordEncoder, AppProperties props, SettingsService settingsService,
                           LeaveService leaveService, WorkingDayCalculator workingDayCalculator) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
        this.holidayRepository = holidayRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.historyRepository = historyRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.absenceRepository = absenceRepository;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
        this.settingsService = settingsService;
        this.leaveService = leaveService;
        this.workingDayCalculator = workingDayCalculator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        bootstrapAdmin();
        if (props.bootstrap().demoData()) {
            bootstrapDemoData();
        }
    }

    private void bootstrapAdmin() {
        if (userRepository.countByRole_Code("ADMIN") > 0) {
            return;
        }
        String email = props.bootstrap().adminEmail().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            log.warn("Bootstrap admin ignoré : l'e-mail {} existe déjà avec un autre rôle", email);
            return;
        }
        Role adminRole = roleRepository.findByCode("ADMIN").orElseThrow();
        User admin = new User();
        admin.setEmail(email);
        admin.setRole(adminRole);
        admin.setPasswordHash(passwordEncoder.encode(props.bootstrap().adminPassword()));
        admin.setEnabled(true);
        admin.setMustChangePassword(true);
        userRepository.save(admin);
        log.info("Compte administrateur initial créé : {} (changement de mot de passe obligatoire à la première connexion)", email);
    }

    /**
     * Jeu de démonstration idempotent : complète aussi une base existante (démo en ligne)
     * avec les nouvelles équipes / comptes manquants, sans dupliquer ce qui existe déjà.
     */
    private void bootstrapDemoData() {
        boolean fresh = departmentRepository.count() == 0;
        if (fresh) {
            log.info("Initialisation des données de démonstration (EMS_DEMO_DATA=true)");
        }
        Map<String, Department> departments = new java.util.LinkedHashMap<>();
        departments.put("DIRECTION", ensureDepartment("DIRECTION", "Direction générale", "Pilotage stratégique de l'entreprise"));
        departments.put("RH", ensureDepartment("RH", "Ressources humaines", "Gestion administrative du personnel"));
        departments.put("IT", ensureDepartment("IT", "Informatique", "Développement et systèmes d'information"));
        departments.put("FINANCE", ensureDepartment("FINANCE", "Finance", "Comptabilité et contrôle de gestion"));
        departments.put("COMMERCIAL", ensureDepartment("COMMERCIAL", "Commercial", "Ventes et relation client"));

        Map<String, Position> positions = new java.util.LinkedHashMap<>();
        positions.put("DIRECTEUR", ensurePosition("DIRECTEUR", "Directeur général", "Direction de l'entreprise"));
        positions.put("RESP_RH", ensurePosition("RESP_RH", "Responsable RH", "Encadrement du service RH"));
        positions.put("RESP_IT", ensurePosition("RESP_IT", "Responsable informatique", "Encadrement de l'équipe IT"));
        positions.put("DEV", ensurePosition("DEV", "Développeur", "Développement d'applications"));
        positions.put("COMPTA", ensurePosition("COMPTA", "Comptable", "Comptabilité générale"));
        positions.put("COMMERCIAL", ensurePosition("COMMERCIAL", "Chargé de clientèle", "Développement commercial"));
        positions.put("RESP_FINANCE", ensurePosition("RESP_FINANCE", "Responsable finance", "Encadrement de l'équipe finance"));
        positions.put("RESP_COMMERCIAL", ensurePosition("RESP_COMMERCIAL", "Responsable commercial", "Encadrement de l'équipe commerciale"));
        positions.put("CONTROLEUR", ensurePosition("CONTROLEUR", "Contrôleur de gestion", "Contrôle budgétaire et pilotage de la performance"));

        if (fresh) {
            seedHolidays();
        }

        // Direction
        User dgUser = demoUser("dg@ems.local", "MANAGER");
        Employee dg = ensureDemoEmployee(dgUser, "EMP-0001", "Nadia", "Khelifi", "FEMALE", LocalDate.of(2020, 1, 15),
                departments.get("DIRECTION"), positions.get("DIRECTEUR"), null, new BigDecimal("6500.00"), "75 000 000");
        // RH
        User rhUser = demoUser("rh@ems.local", "HR_MANAGER");
        ensureDemoEmployee(rhUser, "EMP-0002", "Amina", "Ben Salah", "FEMALE", LocalDate.of(2021, 3, 1),
                departments.get("RH"), positions.get("RESP_RH"), dg, new BigDecimal("4200.00"), "22 000 000");

        // Équipe IT (manager : Karim Trabelsi)
        User managerUser = demoUser("manager@ems.local", "MANAGER");
        Employee managerIt = ensureDemoEmployee(managerUser, "EMP-0003", "Karim", "Trabelsi", "MALE", LocalDate.of(2021, 9, 15),
                departments.get("IT"), positions.get("RESP_IT"), dg, new BigDecimal("4800.00"), "20 000 000");
        User dev1User = demoUser("employe@ems.local", "EMPLOYEE");
        Employee dev1 = ensureDemoEmployee(dev1User, "EMP-0004", "Leila", "Gharbi", "FEMALE", LocalDate.of(2023, 2, 1),
                departments.get("IT"), positions.get("DEV"), managerIt, new BigDecimal("2600.00"), "15 000 000");
        User dev2User = demoUser("employe2@ems.local", "EMPLOYEE");
        ensureDemoEmployee(dev2User, "EMP-0005", "Youssef", "Ayari", "MALE", LocalDate.of(2024, 9, 1),
                departments.get("IT"), positions.get("DEV"), managerIt, new BigDecimal("2400.00"), "12 000 000");
        User dev3User = demoUser("employe4@ems.local", "EMPLOYEE");
        ensureDemoEmployee(dev3User, "EMP-0007", "Mehdi", "Alaoui", "MALE", LocalDate.of(2024, 2, 12),
                departments.get("IT"), positions.get("DEV"), managerIt, new BigDecimal("2500.00"), "66 000 000");

        // Équipe Finance (manager : Salma Idrissi)
        User managerFinUser = demoUser("manager2@ems.local", "MANAGER");
        Employee managerFin = ensureDemoEmployee(managerFinUser, "EMP-0008", "Salma", "Idrissi", "FEMALE", LocalDate.of(2021, 4, 12),
                departments.get("FINANCE"), positions.get("RESP_FINANCE"), dg, new BigDecimal("5000.00"), "66 100 000");
        User fin1User = demoUser("employe3@ems.local", "EMPLOYEE");
        Employee fin1 = ensureDemoEmployee(fin1User, "EMP-0006", "Sarra", "Mejri", "FEMALE", LocalDate.of(2022, 6, 1),
                departments.get("FINANCE"), positions.get("COMPTA"), managerFin, new BigDecimal("2800.00"), "10 000 000");
        if (fin1.getManagerId() == null || fin1.getManagerId().equals(managerIt.getId())) {
            // Rattrapage d'une base déjà initialisée : Sarra (Finance) passe de l'équipe IT à l'équipe Finance.
            fin1.setManagerId(managerFin.getId());
            employeeRepository.save(fin1);
        }
        User fin2User = demoUser("employe5@ems.local", "EMPLOYEE");
        ensureDemoEmployee(fin2User, "EMP-0009", "Omar", "Bennani", "MALE", LocalDate.of(2023, 9, 4),
                departments.get("FINANCE"), positions.get("CONTROLEUR"), managerFin, new BigDecimal("3200.00"), "66 200 000");
        User fin3User = demoUser("employe6@ems.local", "EMPLOYEE");
        ensureDemoEmployee(fin3User, "EMP-0010", "Nada", "Chraibi", "FEMALE", LocalDate.of(2024, 1, 15),
                departments.get("FINANCE"), positions.get("COMPTA"), managerFin, new BigDecimal("2600.00"), "66 300 000");

        // Équipe Commerciale (manager : Yassine El Fassi)
        User managerComUser = demoUser("manager3@ems.local", "MANAGER");
        Employee managerCom = ensureDemoEmployee(managerComUser, "EMP-0011", "Yassine", "El Fassi", "MALE", LocalDate.of(2021, 6, 1),
                departments.get("COMMERCIAL"), positions.get("RESP_COMMERCIAL"), dg, new BigDecimal("4900.00"), "66 400 000");
        User com1User = demoUser("employe7@ems.local", "EMPLOYEE");
        ensureDemoEmployee(com1User, "EMP-0012", "Imane", "Lahlou", "FEMALE", LocalDate.of(2023, 3, 6),
                departments.get("COMMERCIAL"), positions.get("COMMERCIAL"), managerCom, new BigDecimal("2700.00"), "66 500 000");
        User com2User = demoUser("employe8@ems.local", "EMPLOYEE");
        ensureDemoEmployee(com2User, "EMP-0013", "Anas", "Berrada", "MALE", LocalDate.of(2023, 10, 2),
                departments.get("COMMERCIAL"), positions.get("COMMERCIAL"), managerCom, new BigDecimal("2650.00"), "66 600 000");
        User com3User = demoUser("employe9@ems.local", "EMPLOYEE");
        ensureDemoEmployee(com3User, "EMP-0014", "Rania", "Tazi", "FEMALE", LocalDate.of(2024, 5, 20),
                departments.get("COMMERCIAL"), positions.get("COMMERCIAL"), managerCom, new BigDecimal("2550.00"), "66 700 000");

        LocalDate today = LocalDate.now(settingsService.zone());
        for (Employee employee : employeeRepository.findAll()) {
            leaveService.initializeBalances(employee.getId(), today.getYear());
        }

        if (fresh) {
            seedDemoActivity(dgUser, rhUser, dev1User, dev1, managerIt, today);
        }
    }

    private void seedHolidays() {
        List<PublicHoliday> holidays = new ArrayList<>();
        int[] years = {2026, 2027};
        for (int year : years) {
            // Jours fériés marocains à date fixe (calendrier grégorien)
            holidays.add(holiday(LocalDate.of(year, 1, 1), "Nouvel An"));
            holidays.add(holiday(LocalDate.of(year, 1, 11), "Manifeste de l'Indépendance"));
            holidays.add(holiday(LocalDate.of(year, 1, 14), "Nouvel An amazigh (Yennayer)"));
            holidays.add(holiday(LocalDate.of(year, 5, 1), "Fête du Travail"));
            holidays.add(holiday(LocalDate.of(year, 7, 30), "Fête du Trône"));
            holidays.add(holiday(LocalDate.of(year, 8, 14), "Oued Eddahab"));
            holidays.add(holiday(LocalDate.of(year, 8, 20), "Révolution du Roi et du Peuple"));
            holidays.add(holiday(LocalDate.of(year, 8, 21), "Fête de la Jeunesse"));
            holidays.add(holiday(LocalDate.of(year, 10, 31), "Aïd Al Wahda (Fête de l'Unité)"));
            holidays.add(holiday(LocalDate.of(year, 11, 6), "Marche Verte"));
            holidays.add(holiday(LocalDate.of(year, 11, 18), "Fête de l'Indépendance"));
        }
        // Fêtes religieuses (calendrier hégirien) : dates officielles 2026,
        // dates prévisionnelles pour 2027 (modifiables dans l'application)
        holidays.add(holiday(LocalDate.of(2026, 3, 20), "Aïd Al-Fitr (1er jour)"));
        holidays.add(holiday(LocalDate.of(2026, 3, 21), "Aïd Al-Fitr (2e jour)"));
        holidays.add(holiday(LocalDate.of(2026, 5, 27), "Aïd Al-Adha (1er jour)"));
        holidays.add(holiday(LocalDate.of(2026, 5, 28), "Aïd Al-Adha (2e jour)"));
        holidays.add(holiday(LocalDate.of(2026, 6, 17), "1er Moharram (Nouvel An hégirien)"));
        holidays.add(holiday(LocalDate.of(2026, 8, 25), "Aïd Al-Mawlid (1er jour)"));
        holidays.add(holiday(LocalDate.of(2026, 8, 26), "Aïd Al-Mawlid (2e jour)"));
        holidays.add(holiday(LocalDate.of(2027, 3, 10), "Aïd Al-Fitr (1er jour)"));
        holidays.add(holiday(LocalDate.of(2027, 3, 11), "Aïd Al-Fitr (2e jour)"));
        holidays.add(holiday(LocalDate.of(2027, 5, 17), "Aïd Al-Adha (1er jour)"));
        holidays.add(holiday(LocalDate.of(2027, 5, 18), "Aïd Al-Adha (2e jour)"));
        holidays.add(holiday(LocalDate.of(2027, 6, 6), "1er Moharram (Nouvel An hégirien)"));
        holidays.add(holiday(LocalDate.of(2027, 8, 15), "Aïd Al-Mawlid (1er jour)"));
        holidays.add(holiday(LocalDate.of(2027, 8, 16), "Aïd Al-Mawlid (2e jour)"));
        for (PublicHoliday holiday : holidays) {
            if (!holidayRepository.existsByHolidayDate(holiday.getHolidayDate())) {
                holidayRepository.save(holiday);
            }
        }
    }

    private void seedDemoActivity(User dgUser, User rhUser, User dev1User, Employee dev1, Employee manager, LocalDate today) {
        // --- Pointages du jour (si jour ouvré) pour alimenter les tableaux de bord
        if (workingDayCalculator.isWorkingDay(today)) {
            ZoneId zone = settingsService.zone();
            LocalTime start = settingsService.getTime("work.start_time", LocalTime.of(8, 30));
            LocalTime end = settingsService.getTime("work.end_time", LocalTime.of(17, 0));
            for (Employee employee : employeeRepository.findAll()) {
                if (employee.getHireDate().isAfter(today)) {
                    continue;
                }
                AttendanceRecord record = new AttendanceRecord();
                record.setEmployeeId(employee.getId());
                record.setWorkDate(today);
                record.setCheckInAt(today.atTime(start.minusMinutes(5)).atZone(zone).toInstant());
                record.setCheckOutAt(today.atTime(end.plusMinutes(5)).atZone(zone).toInstant());
                record.setStatus(AttendanceStatus.PRESENT);
                record.setLateMinutes(0);
                record.setEarlyLeaveMinutes(0);
                record.setWorkedMinutes((int) java.time.Duration.between(record.getCheckInAt(), record.getCheckOutAt()).toMinutes());
                attendanceRecordRepository.save(record);
            }
        }

        // --- Deux absences de démonstration (une justifiée, une injustifiée) sur un jour ouvré passé
        LocalDate pastDay = today.minusDays(1);
        while (!workingDayCalculator.isWorkingDay(pastDay)) {
            pastDay = pastDay.minusDays(1);
        }
        Absence justified = new Absence();
        justified.setEmployeeId(dev1.getId());
        justified.setStartDate(pastDay);
        justified.setEndDate(pastDay);
        justified.setType(AbsenceType.JUSTIFIED);
        justified.setSource(AbsenceSource.MANUAL);
        justified.setReason("Rendez-vous médical (justificatif fourni au service RH)");
        justified.setRecordedBy(rhUser.getId());
        absenceRepository.save(justified);

        Absence unjustified = new Absence();
        unjustified.setEmployeeId(dev1.getId());
        unjustified.setStartDate(pastDay.minusDays(7));
        unjustified.setEndDate(pastDay.minusDays(7));
        unjustified.setType(AbsenceType.UNJUSTIFIED);
        unjustified.setSource(AbsenceSource.MANUAL);
        unjustified.setReason("Absence non signalée");
        unjustified.setRecordedBy(rhUser.getId());
        absenceRepository.save(unjustified);

        // --- Une demande de congé en attente de validation manager (pour la démonstration du workflow)
        LeaveType annual = leaveTypeRepository.findByCode("ANNUAL").orElse(null);
        if (annual != null && leaveRequestRepository.count() == 0) {
            LocalDate start = nextWorkingDay(today.plusDays(14));
            LocalDate end = nextWorkingDay(start.plusDays(3));
            int days = workingDayCalculator.countWorkingDays(start, end);
            LeaveRequest leave = new LeaveRequest();
            leave.setEmployeeId(dev1.getId());
            leave.setLeaveTypeId(annual.getId());
            leave.setStartDate(start);
            leave.setEndDate(end);
            leave.setWorkingDays(BigDecimal.valueOf(days));
            leave.setReason("Congé annuel — repos personnel");
            leave.setStatus(LeaveStatus.PENDING_MANAGER);
            leave.setManagerId(manager.getId());
            leaveRequestRepository.save(leave);
            LeaveRequestHistory history = new LeaveRequestHistory();
            history.setLeaveRequestId(leave.getId());
            history.setAction(LeaveAction.SUBMITTED);
            history.setToStatus(LeaveStatus.PENDING_MANAGER);
            history.setActorUserId(dev1User.getId());
            history.setComment(leave.getReason());
            historyRepository.save(history);
        }
    }

    private LocalDate nextWorkingDay(LocalDate date) {
        LocalDate d = date;
        Set<DayOfWeek> workingDays = settingsService.getWorkingDays();
        while (!workingDays.contains(d.getDayOfWeek()) || !holidayRepository.findByHolidayDate(d).isEmpty()) {
            d = d.plusDays(1);
        }
        return d;
    }

    private Department ensureDepartment(String code, String name, String description) {
        return departmentRepository.findByCodeIgnoreCase(code)
                .orElseGet(() -> departmentRepository.save(department(code, name, description)));
    }

    private Position ensurePosition(String code, String title, String description) {
        return positionRepository.findByCodeIgnoreCase(code)
                .orElseGet(() -> positionRepository.save(position(code, title, description)));
    }

    private Department department(String code, String name, String description) {
        Department d = new Department();
        d.setCode(code);
        d.setName(name);
        d.setDescription(description);
        d.setActive(true);
        return d;
    }

    private Position position(String code, String title, String description) {
        Position p = new Position();
        p.setCode(code);
        p.setTitle(title);
        p.setDescription(description);
        p.setActive(true);
        return p;
    }

    private Employee ensureDemoEmployee(User user, String number, String firstName, String lastName, String gender,
                                       LocalDate hireDate, Department department, Position position, Employee manager,
                                       BigDecimal salary, String phone) {
        return employeeRepository.findByUserId(user.getId())
                .orElseGet(() -> demoEmployee(user, freeEmployeeNumber(number), firstName, lastName, gender, hireDate,
                        department, position, manager == null ? null : manager.getId(), salary, phone));
    }

    private String freeEmployeeNumber(String preferred) {
        if (!employeeRepository.existsByEmployeeNumber(preferred)) {
            return preferred;
        }
        int n = 100;
        String candidate = "EMP-" + String.format("%04d", n);
        while (employeeRepository.existsByEmployeeNumber(candidate)) {
            n++;
            candidate = "EMP-" + String.format("%04d", n);
        }
        return candidate;
    }

    private PublicHoliday holiday(LocalDate date, String name) {
        PublicHoliday h = new PublicHoliday();
        h.setHolidayDate(date);
        h.setName(name);
        return h;
    }

    private User demoUser(String email, String roleCode) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return userRepository.findByEmailIgnoreCase(email).orElseThrow();
        }
        Role role = roleRepository.findByCode(roleCode).orElseThrow();
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        user.setPasswordHash(passwordEncoder.encode(DEMO_PASSWORD));
        user.setEnabled(true);
        user.setMustChangePassword(false);
        return userRepository.save(user);
    }

    private Employee demoEmployee(User user, String number, String firstName, String lastName, String gender, LocalDate hireDate,
                                  Department department, Position position, Long managerId, BigDecimal salary, String phone) {
        Employee e = new Employee();
        e.setUserId(user.getId());
        e.setEmployeeNumber(number);
        e.setFirstName(firstName);
        e.setLastName(lastName);
        e.setGender(Gender.valueOf(gender));
        e.setHireDate(hireDate);
        e.setDepartmentId(department.getId());
        e.setPositionId(position.getId());
        e.setManagerId(managerId);
        e.setBaseSalary(salary);
        e.setPhone(phone);
        e.setCity("Casablanca");
        e.setNationality("Marocaine");
        e.setStatus(EmployeeStatus.ACTIVE);
        return employeeRepository.save(e);
    }
}
