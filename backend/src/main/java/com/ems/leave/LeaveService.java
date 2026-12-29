package com.ems.leave;

import com.ems.attendance.AttendanceService;
import com.ems.audit.AuditService;
import com.ems.common.PageResponse;
import com.ems.common.exception.ApiException;
import com.ems.employee.TeamAccessService;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.LeaveDtos.BalanceResponse;
import com.ems.leave.LeaveDtos.CancelLeaveRequest;
import com.ems.leave.LeaveDtos.CreateLeaveRequest;
import com.ems.leave.LeaveDtos.DecisionRequest;
import com.ems.leave.LeaveDtos.LeaveHistoryResponse;
import com.ems.leave.LeaveDtos.LeaveRequestResponse;
import com.ems.leave.LeaveDtos.LeaveTypeRequest;
import com.ems.leave.LeaveDtos.LeaveTypeResponse;
import com.ems.leave.LeaveDtos.UpdateBalanceRequest;
import com.ems.leave.entity.LeaveAction;
import com.ems.leave.entity.LeaveBalance;
import com.ems.leave.entity.LeaveRequest;
import com.ems.leave.entity.LeaveRequestHistory;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.entity.LeaveType;
import com.ems.leave.repository.LeaveBalanceRepository;
import com.ems.leave.repository.LeaveRequestHistoryRepository;
import com.ems.leave.repository.LeaveRequestRepository;
import com.ems.leave.repository.LeaveTypeRepository;
import com.ems.notification.NotificationService;
import com.ems.security.CurrentUser;
import com.ems.settings.SettingsService;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class LeaveService {

    private static final List<LeaveStatus> ACTIVE_STATUSES = List.of(LeaveStatus.PENDING_MANAGER, LeaveStatus.PENDING_HR, LeaveStatus.APPROVED);

    private final LeaveTypeRepository leaveTypeRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveRequestHistoryRepository historyRepository;
    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final WorkingDayCalculator workingDayCalculator;
    private final NotificationService notificationService;
    private final AttendanceService attendanceService;
    private final AuditService auditService;
    private final SettingsService settingsService;
    private final TeamAccessService teamAccessService;

    public LeaveService(LeaveTypeRepository leaveTypeRepository, LeaveBalanceRepository leaveBalanceRepository,
                        LeaveRequestRepository leaveRequestRepository, LeaveRequestHistoryRepository historyRepository,
                        EmployeeRepository employeeRepository, UserRepository userRepository,
                        WorkingDayCalculator workingDayCalculator, NotificationService notificationService,
                        AttendanceService attendanceService, AuditService auditService, SettingsService settingsService,
                        TeamAccessService teamAccessService) {
        this.leaveTypeRepository = leaveTypeRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.historyRepository = historyRepository;
        this.employeeRepository = employeeRepository;
        this.userRepository = userRepository;
        this.workingDayCalculator = workingDayCalculator;
        this.notificationService = notificationService;
        this.attendanceService = attendanceService;
        this.auditService = auditService;
        this.settingsService = settingsService;
        this.teamAccessService = teamAccessService;
    }

    // =====================================================================
    // Types de congés
    // =====================================================================

    @Transactional(readOnly = true)
    public List<LeaveTypeResponse> listLeaveTypes(boolean activeOnly) {
        List<LeaveType> types = activeOnly ? leaveTypeRepository.findByActiveTrueOrderByNameAsc() : leaveTypeRepository.findAllByOrderByNameAsc();
        return types.stream().map(LeaveService::toDto).toList();
    }

    @Transactional
    public LeaveTypeResponse createLeaveType(LeaveTypeRequest request) {
        if (leaveTypeRepository.existsByCodeIgnoreCase(request.code().trim())) {
            throw ApiException.conflict("Un type de congé existe déjà avec ce code");
        }
        LeaveType type = new LeaveType();
        type.setCode(request.code().trim().toUpperCase());
        apply(type, request);
        leaveTypeRepository.save(type);
        auditService.log("LEAVE_TYPE_CREATED", "LeaveType", type.getId(), null, toAuditMap(type));
        return toDto(type);
    }

    @Transactional
    public LeaveTypeResponse updateLeaveType(Long id, LeaveTypeRequest request) {
        LeaveType type = leaveTypeRepository.findById(id).orElseThrow(() -> ApiException.notFound("Type de congé introuvable"));
        Map<String, Object> old = toAuditMap(type);
        apply(type, request);
        leaveTypeRepository.save(type);
        auditService.log("LEAVE_TYPE_UPDATED", "LeaveType", type.getId(), old, toAuditMap(type));
        return toDto(type);
    }

    private void apply(LeaveType type, LeaveTypeRequest request) {
        type.setName(request.name().trim());
        type.setDescription(trimToNull(request.description()));
        type.setPaid(request.paid() == null || request.paid());
        type.setDeductsBalance(request.deductsBalance() != null && request.deductsBalance());
        type.setRequiresJustification(request.requiresJustification() != null && request.requiresJustification());
        type.setDefaultAnnualEntitlement(request.defaultAnnualEntitlement() == null ? BigDecimal.ZERO : request.defaultAnnualEntitlement());
        type.setActive(request.active() == null || request.active());
    }

    private static Map<String, Object> toAuditMap(LeaveType t) {
        return Map.of("code", t.getCode(), "name", t.getName(), "deductsBalance", t.isDeductsBalance(),
                "defaultAnnualEntitlement", t.getDefaultAnnualEntitlement(), "active", t.isActive());
    }

    private static LeaveTypeResponse toDto(LeaveType t) {
        return new LeaveTypeResponse(t.getId(), t.getCode(), t.getName(), t.getDescription(), t.isPaid(), t.isDeductsBalance(),
                t.isRequiresJustification(), t.getDefaultAnnualEntitlement(), t.isActive());
    }

    // =====================================================================
    // Soldes
    // =====================================================================

    /**
     * Initialise les soldes d'un nouvel employé pour une année donnée (types qui débitent un solde ou avec droit > 0).
     */
    @Transactional
    public void initializeBalances(Long employeeId, int year) {
        for (LeaveType type : leaveTypeRepository.findByActiveTrueOrderByNameAsc()) {
            boolean tracked = type.isDeductsBalance() || type.getDefaultAnnualEntitlement().compareTo(BigDecimal.ZERO) > 0;
            if (tracked && leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIdAndYear(employeeId, type.getId(), year).isEmpty()) {
                createBalance(employeeId, type, year);
            }
        }
    }

    private LeaveBalance createBalance(Long employeeId, LeaveType type, int year) {
        LeaveBalance balance = new LeaveBalance();
        balance.setEmployeeId(employeeId);
        balance.setLeaveTypeId(type.getId());
        balance.setYear(year);
        balance.setEntitledDays(type.getDefaultAnnualEntitlement() == null ? BigDecimal.ZERO : type.getDefaultAnnualEntitlement());
        balance.setCarriedOverDays(BigDecimal.ZERO);
        balance.setUsedDays(BigDecimal.ZERO);
        return leaveBalanceRepository.save(balance);
    }

    private LeaveBalance getOrCreateBalance(Long employeeId, LeaveType type, int year) {
        return leaveBalanceRepository.findByEmployeeIdAndLeaveTypeIdAndYear(employeeId, type.getId(), year)
                .orElseGet(() -> createBalance(employeeId, type, year));
    }

    @Transactional(readOnly = true)
    public List<BalanceResponse> myBalances(Integer year) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        int targetYear = year == null ? LocalDate.now(settingsService.zone()).getYear() : year;
        List<LeaveBalance> balances = leaveBalanceRepository.findByEmployeeIdAndYearOrderByLeaveTypeIdAsc(employee.getId(), targetYear);
        Map<Long, LeaveType> types = leaveTypeRepository.findAll().stream().collect(Collectors.toMap(LeaveType::getId, Function.identity()));
        return balances.stream().map(b -> toBalanceDto(b, employee.fullName(), types.get(b.getLeaveTypeId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<BalanceResponse> teamBalances(Integer year) {
        Employee manager = teamAccessService.requireCurrentEmployee();
        int targetYear = year == null ? LocalDate.now(settingsService.zone()).getYear() : year;
        List<Long> ids = new ArrayList<>(teamAccessService.activeTeamIds(manager.getId()));
        ids.add(manager.getId());
        return balancesForEmployees(ids, targetYear);
    }

    @Transactional(readOnly = true)
    public List<BalanceResponse> allBalances(Integer year, Long departmentId) {
        int targetYear = year == null ? LocalDate.now(settingsService.zone()).getYear() : year;
        List<Long> employeeIds = employeeRepository.findByStatus(EmployeeStatus.ACTIVE).stream()
                .filter(e -> departmentId == null || departmentId.equals(e.getDepartmentId()))
                .map(Employee::getId).toList();
        return balancesForEmployees(employeeIds, targetYear);
    }

    private List<BalanceResponse> balancesForEmployees(Collection<Long> employeeIds, int year) {
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        List<LeaveBalance> balances = leaveBalanceRepository.findByEmployeeIdInAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(List.copyOf(employeeIds), year);
        Map<Long, Employee> employees = employeeRepository.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Function.identity()));
        Map<Long, LeaveType> types = leaveTypeRepository.findAll().stream().collect(Collectors.toMap(LeaveType::getId, Function.identity()));
        return balances.stream().map(b -> {
            Employee e = employees.get(b.getEmployeeId());
            return toBalanceDto(b, e == null ? "?" : e.fullName(), types.get(b.getLeaveTypeId()));
        }).toList();
    }

    @Transactional
    public BalanceResponse updateBalance(Long id, UpdateBalanceRequest request) {
        LeaveBalance balance = leaveBalanceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Solde introuvable"));
        Map<String, Object> old = Map.of("entitledDays", balance.getEntitledDays(), "carriedOverDays", balance.getCarriedOverDays(),
                "usedDays", balance.getUsedDays(), "reason", request.reason().trim());
        balance.setEntitledDays(request.entitledDays());
        balance.setCarriedOverDays(request.carriedOverDays());
        leaveBalanceRepository.save(balance);
        Employee employee = employeeRepository.findById(balance.getEmployeeId()).orElse(null);
        LeaveType type = leaveTypeRepository.findById(balance.getLeaveTypeId()).orElse(null);
        Map<String, Object> neu = Map.of("entitledDays", balance.getEntitledDays(), "carriedOverDays", balance.getCarriedOverDays(),
                "usedDays", balance.getUsedDays(), "reason", request.reason().trim());
        auditService.log("LEAVE_BALANCE_UPDATED", "LeaveBalance", balance.getId(), old, neu);
        return toBalanceDto(balance, employee == null ? "?" : employee.fullName(), type);
    }

    private static BalanceResponse toBalanceDto(LeaveBalance b, String employeeName, LeaveType type) {
        return new BalanceResponse(b.getId(), b.getEmployeeId(), employeeName, b.getLeaveTypeId(),
                type == null ? "?" : type.getCode(), type == null ? "?" : type.getName(), b.getYear(),
                b.getEntitledDays(), b.getCarriedOverDays(), b.getUsedDays(), b.remaining(), type != null && type.isDeductsBalance());
    }

    // =====================================================================
    // Demandes de congé
    // =====================================================================

    @Transactional
    public LeaveRequestResponse submit(CreateLeaveRequest request) {
        CurrentUser cu = CurrentUser.get();
        Employee employee = teamAccessService.requireCurrentEmployee();
        LeaveType type = leaveTypeRepository.findById(request.leaveTypeId())
                .orElseThrow(() -> ApiException.notFound("Type de congé introuvable"));
        if (!type.isActive()) {
            throw ApiException.unprocessable("Ce type de congé n'est plus actif");
        }
        if (request.endDate().isBefore(request.startDate())) {
            throw ApiException.badRequest("La date de fin doit être postérieure ou égale à la date de début");
        }
        LocalDate today = LocalDate.now(settingsService.zone());
        if (request.startDate().isBefore(today)) {
            throw ApiException.unprocessable("Impossible de demander un congé dont la date de début est passée");
        }
        if (type.isRequiresJustification() && (request.reason() == null || request.reason().isBlank())) {
            throw ApiException.unprocessable("Un motif est obligatoire pour ce type de congé (justificatif requis)");
        }
        List<LeaveRequest> overlapping = leaveRequestRepository.findByEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                employee.getId(), ACTIVE_STATUSES, request.endDate(), request.startDate());
        if (!overlapping.isEmpty()) {
            throw ApiException.conflict("Une demande active (en attente ou approuvée) existe déjà sur cette période");
        }
        int workingDays = workingDayCalculator.countWorkingDays(request.startDate(), request.endDate());
        if (workingDays == 0) {
            throw ApiException.unprocessable("La période sélectionnée ne contient aucun jour ouvré");
        }
        BigDecimal days = BigDecimal.valueOf(workingDays);
        int balanceYear = request.startDate().getYear();
        if (type.isDeductsBalance()) {
            LeaveBalance balance = getOrCreateBalance(employee.getId(), type, balanceYear);
            if (balance.remaining().compareTo(days) < 0) {
                throw ApiException.unprocessable("Solde insuffisant pour " + type.getName() + " : " + balance.remaining().stripTrailingZeros().toPlainString()
                        + " jour(s) disponible(s) pour " + workingDays + " jour(s) demandé(s)");
            }
        }

        // Les demandes d'un responsable RH sont validées directement par l'administrateur
        // (sans avis manager et sans auto-validation RH).
        boolean requesterIsHr = isHrManager(employee);
        Long managerId = requesterIsHr ? null : employee.getManagerId();
        if (managerId != null) {
            Employee manager = employeeRepository.findById(managerId).orElse(null);
            if (manager == null || manager.getStatus() != EmployeeStatus.ACTIVE || manager.getUserId().equals(cu.id())) {
                managerId = null;
            }
        }
        LeaveStatus status = managerId != null ? LeaveStatus.PENDING_MANAGER : LeaveStatus.PENDING_HR;

        LeaveRequest leave = new LeaveRequest();
        leave.setEmployeeId(employee.getId());
        leave.setLeaveTypeId(type.getId());
        leave.setStartDate(request.startDate());
        leave.setEndDate(request.endDate());
        leave.setWorkingDays(days);
        leave.setReason(trimToNull(request.reason()));
        leave.setStatus(status);
        leave.setManagerId(managerId);
        leaveRequestRepository.save(leave);
        addHistory(leave, LeaveAction.SUBMITTED, null, status, cu.id(), leave.getReason());
        auditService.log("LEAVE_SUBMITTED", "LeaveRequest", leave.getId(), null, toAuditMap(leave));

        if (managerId != null) {
            Long managerUserId = employeeRepository.findById(managerId).map(Employee::getUserId).orElse(null);
            notificationService.notify(managerUserId, "LEAVE_SUBMITTED", "Nouvelle demande de congé",
                    employee.fullName() + " a soumis une demande de " + type.getName() + " du " + request.startDate() + " au " + request.endDate() + ".",
                    "LEAVE_REQUEST", leave.getId());
        } else if (requesterIsHr) {
            notifyAdmins("LEAVE_SUBMITTED", "Demande de congé d'un responsable RH à valider",
                    employee.fullName() + " (responsable RH) a soumis une demande de " + type.getName() + " du "
                            + request.startDate() + " au " + request.endDate() + ". Elle doit être validée ou refusée par l'administrateur.",
                    leave.getId());
        } else {
            notifyHr("LEAVE_SUBMITTED", "Demande de congé à valider",
                    employee.fullName() + " a soumis une demande de " + type.getName() + " du " + request.startDate() + " au " + request.endDate() + ".",
                    leave.getId());
        }
        return toDto(leave);
    }

    @Transactional
    public LeaveRequestResponse managerDecision(Long id, DecisionRequest request) {
        CurrentUser cu = CurrentUser.get();
        LeaveRequest leave = findRequest(id);
        if (leave.getStatus() != LeaveStatus.PENDING_MANAGER) {
            throw ApiException.conflict("Cette demande n'est pas en attente de validation manager");
        }
        Employee manager = teamAccessService.requireCurrentEmployee();
        if (leave.getManagerId() == null || !leave.getManagerId().equals(manager.getId())) {
            throw ApiException.forbidden("Vous n'êtes pas le manager désigné pour cette demande");
        }
        Employee requester = teamAccessService.findEmployee(leave.getEmployeeId());
        if (requester.getUserId().equals(cu.id())) {
            throw ApiException.forbidden("Vous ne pouvez pas valider votre propre demande");
        }
        LeaveStatus from = leave.getStatus();
        boolean approved = Boolean.TRUE.equals(request.approved());
        leave.setManagerReviewedBy(cu.id());
        leave.setManagerReviewedAt(Instant.now());
        leave.setManagerComment(trimToNull(request.comment()));
        leave.setStatus(approved ? LeaveStatus.PENDING_HR : LeaveStatus.REJECTED_BY_MANAGER);
        leaveRequestRepository.save(leave);
        addHistory(leave, approved ? LeaveAction.MANAGER_APPROVED : LeaveAction.MANAGER_REJECTED, from, leave.getStatus(), cu.id(), leave.getManagerComment());
        auditService.log(approved ? "LEAVE_MANAGER_APPROVED" : "LEAVE_MANAGER_REJECTED", "LeaveRequest", leave.getId(),
                Map.of("status", from.name()), toAuditMap(leave));
        if (approved) {
            notifyHr("LEAVE_MANAGER_APPROVED", "Demande de congé à valider (RH)",
                    "La demande de " + requester.fullName() + " a été validée par son manager et attend la validation RH.", leave.getId());
        } else {
            notificationService.notify(requester.getUserId(), "LEAVE_REJECTED_BY_MANAGER", "Demande de congé refusée par votre manager",
                    "Votre demande de congé du " + leave.getStartDate() + " au " + leave.getEndDate() + " a été refusée par votre manager.",
                    "LEAVE_REQUEST", leave.getId());
        }
        return toDto(leave);
    }

    @Transactional
    public LeaveRequestResponse hrDecision(Long id, DecisionRequest request) {
        CurrentUser cu = CurrentUser.get();
        LeaveRequest leave = findRequest(id);
        if (leave.getStatus() != LeaveStatus.PENDING_HR) {
            throw ApiException.conflict("Cette demande n'est pas en attente de validation RH");
        }
        Employee requester = teamAccessService.findEmployee(leave.getEmployeeId());
        if (requester.getUserId().equals(cu.id())) {
            throw ApiException.forbidden("Vous ne pouvez pas valider votre propre demande");
        }
        boolean requesterIsHr = isHrManager(requester);
        boolean reviewerIsAdmin = "ADMIN".equals(cu.roleCode());
        if (requesterIsHr && !reviewerIsAdmin) {
            throw ApiException.forbidden("Les demandes de congé d'un responsable RH sont validées par l'administrateur");
        }
        if (!requesterIsHr && reviewerIsAdmin) {
            throw ApiException.forbidden("En tant qu'administrateur, vous ne pouvez valider que les demandes des responsables RH");
        }
        LeaveStatus from = leave.getStatus();
        boolean approved = Boolean.TRUE.equals(request.approved());
        if (approved) {
            LeaveType type = leaveTypeRepository.findById(leave.getLeaveTypeId())
                    .orElseThrow(() -> ApiException.notFound("Type de congé introuvable"));
            if (type.isDeductsBalance()) {
                int year = leave.getStartDate().getYear();
                getOrCreateBalance(leave.getEmployeeId(), type, year);
                LeaveBalance balance = leaveBalanceRepository.findForUpdate(leave.getEmployeeId(), type.getId(), year)
                        .orElseThrow(() -> ApiException.notFound("Solde introuvable"));
                if (balance.remaining().compareTo(leave.getWorkingDays()) < 0) {
                    throw ApiException.unprocessable("Solde insuffisant pour valider cette demande : "
                            + balance.remaining().stripTrailingZeros().toPlainString() + " jour(s) disponible(s)");
                }
                balance.setUsedDays(balance.getUsedDays().add(leave.getWorkingDays()));
                leaveBalanceRepository.save(balance);
            }
            leave.setStatus(LeaveStatus.APPROVED);
            attendanceService.removeAutoUnjustifiedAbsences(leave.getEmployeeId(), leave.getStartDate(), leave.getEndDate());
        } else {
            leave.setStatus(LeaveStatus.REJECTED_BY_HR);
        }
        leave.setHrReviewedBy(cu.id());
        leave.setHrReviewedAt(Instant.now());
        leave.setHrComment(trimToNull(request.comment()));
        leaveRequestRepository.save(leave);
        addHistory(leave, approved ? LeaveAction.HR_APPROVED : LeaveAction.HR_REJECTED, from, leave.getStatus(), cu.id(), leave.getHrComment());
        auditService.log(approved ? "LEAVE_HR_APPROVED" : "LEAVE_HR_REJECTED", "LeaveRequest", leave.getId(),
                Map.of("status", from.name()), toAuditMap(leave));
        String decidedBy = reviewerIsAdmin ? "l'administrateur" : "le service RH";
        notificationService.notify(requester.getUserId(), approved ? "LEAVE_APPROVED" : "LEAVE_REJECTED_BY_HR",
                approved ? "Demande de congé approuvée" : "Demande de congé refusée par " + decidedBy,
                "Votre demande de congé du " + leave.getStartDate() + " au " + leave.getEndDate() + " a été "
                        + (approved ? "approuvée" : "refusée") + " par " + decidedBy + ".",
                "LEAVE_REQUEST", leave.getId());
        return toDto(leave);
    }

    @Transactional
    public LeaveRequestResponse cancel(Long id, CancelLeaveRequest request) {
        CurrentUser cu = CurrentUser.get();
        LeaveRequest leave = findRequest(id);
        Employee requester = teamAccessService.findEmployee(leave.getEmployeeId());
        boolean owner = requester.getUserId().equals(cu.id());
        LocalDate today = LocalDate.now(settingsService.zone());
        LeaveStatus from = leave.getStatus();

        if (from == LeaveStatus.CANCELLED || from == LeaveStatus.REJECTED_BY_MANAGER || from == LeaveStatus.REJECTED_BY_HR) {
            throw ApiException.conflict("Cette demande est déjà clôturée et ne peut pas être annulée");
        }
        boolean refund = false;
        if (owner) {
            if (from == LeaveStatus.PENDING_MANAGER || from == LeaveStatus.PENDING_HR) {
                // annulation simple, aucun solde débité
            } else if (from == LeaveStatus.APPROVED && today.isBefore(leave.getStartDate())) {
                refund = true;
            } else if (from == LeaveStatus.APPROVED) {
                throw ApiException.forbidden("Un congé approuvé déjà commencé ne peut être annulé que par le service RH");
            }
        } else {
            boolean canCancelAny = cu.hasPermission("leave:manage")
                    || ("ADMIN".equals(cu.roleCode()) && cu.hasPermission("leave:review:hr")
                    && userRepository.findById(requester.getUserId()).map(u -> "HR_MANAGER".equals(u.getRole().getCode())).orElse(false));
            if (!canCancelAny) {
                throw ApiException.forbidden("Vous n'êtes pas autorisé à annuler cette demande");
            }
            if (from == LeaveStatus.APPROVED && today.isBefore(leave.getStartDate())) {
                refund = true;
            }
            if (requester.getUserId().equals(cu.id())) {
                throw ApiException.forbidden("Vous ne pouvez pas annuler votre propre demande via cette action");
            }
        }
        if (refund) {
            LeaveType type = leaveTypeRepository.findById(leave.getLeaveTypeId()).orElse(null);
            if (type != null && type.isDeductsBalance()) {
                leaveBalanceRepository.findForUpdate(leave.getEmployeeId(), type.getId(), leave.getStartDate().getYear()).ifPresent(balance -> {
                    BigDecimal newUsed = balance.getUsedDays().subtract(leave.getWorkingDays());
                    balance.setUsedDays(newUsed.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : newUsed);
                    leaveBalanceRepository.save(balance);
                });
            }
        }
        leave.setStatus(LeaveStatus.CANCELLED);
        leave.setCancelledBy(cu.id());
        leave.setCancelledAt(Instant.now());
        leave.setCancellationReason(trimToNull(request == null ? null : request.reason()));
        leaveRequestRepository.save(leave);
        addHistory(leave, LeaveAction.CANCELLED, from, LeaveStatus.CANCELLED, cu.id(), leave.getCancellationReason());
        auditService.log("LEAVE_CANCELLED", "LeaveRequest", leave.getId(), Map.of("status", from.name()), toAuditMap(leave));
        if (!owner) {
            notificationService.notify(requester.getUserId(), "LEAVE_CANCELLED", "Demande de congé annulée",
                    "Votre demande de congé du " + leave.getStartDate() + " au " + leave.getEndDate() + " a été annulée.",
                    "LEAVE_REQUEST", leave.getId());
        }
        return toDto(leave);
    }

    /** Nombre de demandes de congé qui attendent encore la décision de ce manager. */
    @Transactional(readOnly = true)
    public long countPendingManagerApprovals(Long managerId) {
        return leaveRequestRepository.countByManagerIdAndStatus(managerId, LeaveStatus.PENDING_MANAGER);
    }

    /**
     * Lorsqu'un employé change de manager, ses demandes encore en attente de validation manager
     * sont réaffectées au nouveau manager (ou routées vers le service RH s'il n'a plus de manager),
     * avec une ligne d'historique REASSIGNED pour garder la traçabilité.
     */
    @Transactional
    public int reassignPendingRequestsOnManagerChange(Employee employee, Long oldManagerId, Long newManagerId, Long actorUserId) {
        if (oldManagerId == null || oldManagerId.equals(newManagerId)) {
            return 0;
        }
        List<LeaveRequest> pending = leaveRequestRepository.findByEmployeeIdAndManagerIdAndStatus(
                employee.getId(), oldManagerId, LeaveStatus.PENDING_MANAGER);
        if (pending.isEmpty()) {
            return 0;
        }
        Employee newManager = newManagerId == null ? null : employeeRepository.findById(newManagerId).orElse(null);
        for (LeaveRequest leave : pending) {
            LeaveStatus from = leave.getStatus();
            if (newManager == null) {
                leave.setManagerId(null);
                leave.setStatus(LeaveStatus.PENDING_HR);
                leaveRequestRepository.save(leave);
                addHistory(leave, LeaveAction.REASSIGNED, from, LeaveStatus.PENDING_HR, actorUserId,
                        "Demande réacheminée vers le service RH (changement de manager)");
                notifyHr("LEAVE_SUBMITTED", "Demande de congé à valider",
                        employee.fullName() + " a une demande de congé du " + leave.getStartDate() + " au " + leave.getEndDate()
                                + " réacheminée vers le service RH (changement de manager).", leave.getId());
            } else {
                leave.setManagerId(newManager.getId());
                leaveRequestRepository.save(leave);
                addHistory(leave, LeaveAction.REASSIGNED, from, from, actorUserId,
                        "Demande réaffectée au nouveau manager : " + newManager.fullName());
                notificationService.notify(newManager.getUserId(), "LEAVE_SUBMITTED", "Nouvelle demande de congé",
                        employee.fullName() + " a une demande de congé du " + leave.getStartDate() + " au " + leave.getEndDate()
                                + " réaffectée à votre équipe (changement de manager).", "LEAVE_REQUEST", leave.getId());
            }
            auditService.log("LEAVE_REASSIGNED", "LeaveRequest", leave.getId(),
                    Map.of("managerId", String.valueOf(oldManagerId)),
                    Map.of("managerId", String.valueOf(leave.getManagerId()), "status", leave.getStatus().name()));
        }
        return pending.size();
    }

    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listMine(LeaveStatus status, int page, int size) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        Specification<LeaveRequest> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("employeeId"), employee.getId()));
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        return mapPage(leaveRequestRepository.findAll(spec, PageRequest.of(page, size, Sort.by("createdAt").descending())));
    }

    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listTeam(LeaveStatus status, int page, int size) {
        Employee manager = teamAccessService.requireCurrentEmployee();
        List<Long> teamIds = new ArrayList<>(teamAccessService.activeTeamIds(manager.getId()));
        teamIds.add(manager.getId());
        Specification<LeaveRequest> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.or(root.get("employeeId").in(teamIds), cb.equal(root.get("managerId"), manager.getId())));
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        return mapPage(leaveRequestRepository.findAll(spec, PageRequest.of(page, size, Sort.by("createdAt").descending())));
    }

    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listAll(LeaveStatus status, Long employeeId, int page, int size) {
        CurrentUser cu = CurrentUser.get();
        // Un rôle limité à la validation finale (ex. ADMIN) ne voit que les demandes des responsables RH.
        List<Long> restrictedEmployeeIds = cu.hasPermission("leave:read:all") ? null : hrManagerEmployeeIds();
        Specification<LeaveRequest> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (restrictedEmployeeIds != null) {
                if (restrictedEmployeeIds.isEmpty()) {
                    p.add(cb.disjunction());
                } else {
                    p.add(root.get("employeeId").in(restrictedEmployeeIds));
                }
            }
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            if (employeeId != null) {
                p.add(cb.equal(root.get("employeeId"), employeeId));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        return mapPage(leaveRequestRepository.findAll(spec, PageRequest.of(page, size, Sort.by("createdAt").descending())));
    }

    @Transactional(readOnly = true)
    public LeaveRequestResponse get(Long id) {
        LeaveRequest leave = findRequest(id);
        checkCanView(leave);
        return toDto(leave);
    }

    @Transactional(readOnly = true)
    public List<LeaveHistoryResponse> history(Long id) {
        LeaveRequest leave = findRequest(id);
        checkCanView(leave);
        List<LeaveRequestHistory> rows = historyRepository.findByLeaveRequestIdOrderByCreatedAtAscIdAsc(leave.getId());
        Set<Long> userIds = rows.stream().map(LeaveRequestHistory::getActorUserId).collect(Collectors.toSet());
        Map<Long, String> emails = userRepository.findAllById(userIds).stream().collect(Collectors.toMap(User::getId, User::getEmail));
        return rows.stream().map(h -> new LeaveHistoryResponse(h.getId(), h.getAction().name(), h.getFromStatus(), h.getToStatus(),
                h.getActorUserId(), emails.get(h.getActorUserId()), h.getComment(), h.getCreatedAt())).toList();
    }

    private void checkCanView(LeaveRequest leave) {
        CurrentUser cu = CurrentUser.get();
        if (cu.hasPermission("leave:read:all")) {
            return;
        }
        Employee employee = teamAccessService.findEmployee(leave.getEmployeeId());
        if (employee.getUserId().equals(cu.id())) {
            return;
        }
        if (cu.hasPermission("leave:review:hr") && isHrManager(employee)) {
            return;
        }
        Employee current = employeeRepository.findByUserId(cu.id()).orElse(null);
        if (current != null && (current.getId().equals(leave.getManagerId()) || current.getId().equals(employee.getManagerId()))) {
            return;
        }
        throw ApiException.forbidden("Vous n'êtes pas autorisé à consulter cette demande");
    }

    private LeaveRequest findRequest(Long id) {
        return leaveRequestRepository.findById(id).orElseThrow(() -> ApiException.notFound("Demande de congé introuvable"));
    }

    private void addHistory(LeaveRequest leave, LeaveAction action, LeaveStatus from, LeaveStatus to, Long actorId, String comment) {
        LeaveRequestHistory h = new LeaveRequestHistory();
        h.setLeaveRequestId(leave.getId());
        h.setAction(action);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setActorUserId(actorId);
        h.setComment(comment);
        historyRepository.save(h);
    }

    private void notifyHr(String type, String title, String message, Long leaveId) {
        notificationService.notifyRole("HR_MANAGER", type, title, message, "LEAVE_REQUEST", leaveId);
    }

    /** Notifie les administrateurs : ce sont eux qui valident les demandes de congé des responsables RH. */
    private void notifyAdmins(String type, String title, String message, Long leaveId) {
        userRepository.findByRole_Code("ADMIN").forEach(admin -> notificationService.notify(admin.getId(), type, title, message, "LEAVE_REQUEST", leaveId));
    }

    private boolean isHrManager(Employee employee) {
        return employee.getUserId() != null && userRepository.findById(employee.getUserId())
                .map(u -> u.getRole() != null && "HR_MANAGER".equals(u.getRole().getCode())).orElse(false);
    }

    private List<Long> hrManagerEmployeeIds() {
        return userRepository.findByRole_Code("HR_MANAGER").stream()
                .map(User::getId)
                .map(employeeRepository::findByUserId)
                .flatMap(java.util.Optional::stream)
                .map(Employee::getId)
                .toList();
    }

    private Map<String, Object> toAuditMap(LeaveRequest l) {
        return Map.of("employeeId", l.getEmployeeId(), "status", l.getStatus().name(),
                "startDate", l.getStartDate().toString(), "endDate", l.getEndDate().toString(),
                "workingDays", l.getWorkingDays());
    }

    private PageResponse<LeaveRequestResponse> mapPage(Page<LeaveRequest> page) {
        return new PageResponse<>(mapRequests(page.getContent()), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    private LeaveRequestResponse toDto(LeaveRequest leave) {
        return mapRequests(List.of(leave)).getFirst();
    }

    private List<LeaveRequestResponse> mapRequests(List<LeaveRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Set<Long> employeeIds = new HashSet<>();
        Set<Long> typeIds = new HashSet<>();
        for (LeaveRequest r : requests) {
            employeeIds.add(r.getEmployeeId());
            if (r.getManagerId() != null) {
                employeeIds.add(r.getManagerId());
            }
            typeIds.add(r.getLeaveTypeId());
        }
        Map<Long, String> names = employeeRepository.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Employee::fullName));
        Map<Long, LeaveType> types = leaveTypeRepository.findAllById(typeIds).stream().collect(Collectors.toMap(LeaveType::getId, Function.identity()));
        return requests.stream().map(r -> {
            LeaveType t = types.get(r.getLeaveTypeId());
            return new LeaveRequestResponse(r.getId(), r.getEmployeeId(), names.getOrDefault(r.getEmployeeId(), "?"),
                    r.getLeaveTypeId(), t == null ? "?" : t.getCode(), t == null ? "?" : t.getName(),
                    r.getStartDate(), r.getEndDate(), r.getWorkingDays(), r.getReason(), r.getStatus(),
                    r.getManagerId(), r.getManagerId() == null ? null : names.get(r.getManagerId()),
                    r.getManagerReviewedBy(), r.getManagerComment(), r.getManagerReviewedAt(),
                    r.getHrReviewedBy(), r.getHrComment(), r.getHrReviewedAt(),
                    r.getCancelledBy(), r.getCancelledAt(), r.getCancellationReason(), r.getCreatedAt(), r.getVersion());
        }).toList();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
