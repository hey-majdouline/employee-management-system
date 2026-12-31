package com.ems.attendance;

import com.ems.attendance.AttendanceDtos.AbsenceRequest;
import com.ems.attendance.AttendanceDtos.AbsenceResponse;
import com.ems.attendance.AttendanceDtos.AttendanceResponse;
import com.ems.attendance.AttendanceDtos.CorrectionRequest;
import com.ems.attendance.AttendanceDtos.CorrectionResponse;
import com.ems.attendance.AttendanceDtos.JustificationRequest;
import com.ems.attendance.AttendanceDtos.JustificationReviewRequest;
import com.ems.attendance.entity.Absence;
import com.ems.attendance.entity.AbsenceJustificationStatus;
import com.ems.attendance.entity.AbsenceSource;
import com.ems.attendance.entity.AbsenceType;
import com.ems.attendance.entity.AttendanceCorrection;
import com.ems.attendance.entity.AttendanceRecord;
import com.ems.attendance.entity.AttendanceStatus;
import com.ems.attendance.repository.AbsenceRepository;
import com.ems.attendance.repository.AttendanceCorrectionRepository;
import com.ems.attendance.repository.AttendanceRecordRepository;
import com.ems.audit.AuditService;
import com.ems.common.exception.ApiException;
import com.ems.document.storage.FileStorageService;
import com.ems.employee.TeamAccessService;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.leave.WorkingDayCalculator;
import com.ems.leave.entity.LeaveStatus;
import com.ems.leave.repository.LeaveRequestRepository;
import com.ems.notification.NotificationService;
import com.ems.security.CurrentUser;
import com.ems.settings.SettingsService;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Pointage, corrections RH, absences et clôture de journée.
 * Toutes les dates/heures "métier" sont calculées dans le fuseau horaire configuré (app.timezone).
 */
@Service
public class AttendanceService {

    public static final int ABSENCE_LOOKBACK_DAYS = 7;
    public static final long JUSTIFICATION_ATTACHMENT_MAX_BYTES = 10L * 1024 * 1024;

    /** Types de pièces jointes acceptés : extension → type MIME stocké (jamais le type déclaré par le client). */
    private static final Map<String, String> ATTACHMENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "webp", "image/webp",
            "doc", "application/msword",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "odt", "application/vnd.oasis.opendocument.text"
    );

    private final AttendanceRecordRepository recordRepository;
    private final AttendanceCorrectionRepository correctionRepository;
    private final AbsenceRepository absenceRepository;
    private final EmployeeRepository employeeRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final TeamAccessService teamAccessService;
    private final WorkingDayCalculator workingDayCalculator;
    private final SettingsService settingsService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;

    public AttendanceService(AttendanceRecordRepository recordRepository, AttendanceCorrectionRepository correctionRepository,
                             AbsenceRepository absenceRepository, EmployeeRepository employeeRepository,
                             LeaveRequestRepository leaveRequestRepository, TeamAccessService teamAccessService,
                             WorkingDayCalculator workingDayCalculator, SettingsService settingsService,
                             NotificationService notificationService, AuditService auditService, UserRepository userRepository,
                             FileStorageService fileStorageService) {
        this.recordRepository = recordRepository;
        this.correctionRepository = correctionRepository;
        this.absenceRepository = absenceRepository;
        this.employeeRepository = employeeRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.teamAccessService = teamAccessService;
        this.workingDayCalculator = workingDayCalculator;
        this.settingsService = settingsService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
    }

    private ZoneId zone() {
        return settingsService.zone();
    }

    private LocalTime workStart() {
        return settingsService.getTime("work.start_time", LocalTime.of(8, 30));
    }

    private LocalTime workEnd() {
        return settingsService.getTime("work.end_time", LocalTime.of(17, 0));
    }

    private int lateTolerance() {
        return settingsService.getInt("work.late_tolerance_minutes", 10);
    }

    private int computeLateMinutes(LocalDate workDate, Instant checkIn) {
        if (checkIn == null) {
            return 0;
        }
        LocalDateTime arrival = LocalDateTime.ofInstant(checkIn, zone());
        LocalDateTime threshold = LocalDateTime.of(workDate, workStart().plusMinutes(lateTolerance()));
        long minutes = Duration.between(threshold, arrival).toMinutes();
        return (int) Math.max(0, minutes);
    }

    private int computeEarlyLeaveMinutes(LocalDate workDate, Instant checkOut) {
        if (checkOut == null) {
            return 0;
        }
        LocalDateTime departure = LocalDateTime.ofInstant(checkOut, zone());
        LocalDateTime expectedEnd = LocalDateTime.of(workDate, workEnd());
        long minutes = Duration.between(departure, expectedEnd).toMinutes();
        return (int) Math.max(0, minutes);
    }

    private Integer computeWorkedMinutes(Instant checkIn, Instant checkOut) {
        if (checkIn == null || checkOut == null) {
            return null;
        }
        return (int) Math.max(0, Duration.between(checkIn, checkOut).toMinutes());
    }

    private boolean hasApprovedLeave(Long employeeId, LocalDate date) {
        return !leaveRequestRepository.findByEmployeeIdAndStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                employeeId, LeaveStatus.APPROVED, date, date).isEmpty();
    }

    // =====================================================================
    // Pointage
    // =====================================================================

    @Transactional
    public AttendanceResponse checkIn() {
        CurrentUser cu = CurrentUser.get();
        Employee employee = teamAccessService.requireCurrentEmployee();
        if (employee.getStatus() != EmployeeStatus.ACTIVE) {
            throw ApiException.forbidden("Un employé archivé ne peut pas pointer");
        }
        ZonedDateTime now = ZonedDateTime.now(zone());
        LocalDate today = now.toLocalDate();
        if (!workingDayCalculator.isWorkingDay(today)) {
            throw ApiException.unprocessable("Pointage impossible : aujourd'hui n'est pas un jour ouvré (week-end ou jour férié)");
        }
        if (hasApprovedLeave(employee.getId(), today)) {
            throw ApiException.unprocessable("Pointage impossible : vous êtes en congé approuvé aujourd'hui");
        }
        if (recordRepository.existsByEmployeeIdAndWorkDate(employee.getId(), today)) {
            throw ApiException.conflict("Vous avez déjà pointé aujourd'hui");
        }
        AttendanceRecord record = new AttendanceRecord();
        record.setEmployeeId(employee.getId());
        record.setWorkDate(today);
        record.setCheckInAt(now.toInstant());
        record.setStatus(AttendanceStatus.OPEN);
        record.setLateMinutes(computeLateMinutes(today, record.getCheckInAt()));
        recordRepository.save(record);
        auditService.log("ATTENDANCE_CHECK_IN", "AttendanceRecord", record.getId(), null, toAuditMap(record));
        return toDto(record, employee.fullName());
    }

    @Transactional
    public AttendanceResponse checkOut() {
        CurrentUser cu = CurrentUser.get();
        Employee employee = teamAccessService.requireCurrentEmployee();
        LocalDate today = LocalDate.now(zone());
        AttendanceRecord record = recordRepository.findByEmployeeIdAndWorkDate(employee.getId(), today)
                .orElseThrow(() -> ApiException.unprocessable("Aucun pointage d'arrivée n'a été enregistré aujourd'hui"));
        if (record.getStatus() != AttendanceStatus.OPEN || record.getCheckOutAt() != null) {
            throw ApiException.conflict("Vous avez déjà pointé votre départ aujourd'hui");
        }
        String oldStatus = record.getStatus().name();
        record.setCheckOutAt(Instant.now());
        record.setEarlyLeaveMinutes(computeEarlyLeaveMinutes(record.getWorkDate(), record.getCheckOutAt()));
        record.setWorkedMinutes(computeWorkedMinutes(record.getCheckInAt(), record.getCheckOutAt()));
        record.setStatus(record.getWorkedMinutes() != null && record.getWorkedMinutes() > 0 ? AttendanceStatus.PRESENT : AttendanceStatus.INCOMPLETE);
        recordRepository.save(record);
        if (record.getStatus() == AttendanceStatus.PRESENT) {
            removeAutoUnjustifiedAbsences(employee.getId(), today, today);
        }
        auditService.log("ATTENDANCE_CHECK_OUT", "AttendanceRecord", record.getId(),
                Map.of("status", oldStatus), toAuditMap(record));
        return toDto(record, employee.fullName());
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> listMine(LocalDate from, LocalDate to) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        return mapRecords(recordRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateDesc(
                employee.getId(), defaultFrom(from), defaultTo(to)));
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> listTeam(LocalDate from, LocalDate to) {
        Employee manager = teamAccessService.requireCurrentEmployee();
        List<Long> ids = new ArrayList<>(teamAccessService.activeTeamIds(manager.getId()));
        ids.add(manager.getId());
        return mapRecords(recordRepository.findByEmployeeIdInAndWorkDateBetweenOrderByWorkDateDesc(ids, defaultFrom(from), defaultTo(to)));
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> listAll(Long employeeId, LocalDate from, LocalDate to) {
        LocalDate start = defaultFrom(from);
        LocalDate end = defaultTo(to);
        if (employeeId != null) {
            return mapRecords(recordRepository.findByWorkDateBetweenAndEmployeeIdOrderByWorkDateDesc(start, end, employeeId));
        }
        return mapRecords(recordRepository.findByWorkDateBetweenOrderByWorkDateDesc(start, end));
    }

    @Transactional
    public AttendanceResponse correct(Long id, CorrectionRequest request) {
        CurrentUser cu = CurrentUser.get();
        AttendanceRecord record = recordRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Pointage introuvable"));
        if (request.checkInAt() == null && request.checkOutAt() == null) {
            throw ApiException.badRequest("Au moins une heure d'arrivée ou de départ doit être renseignée");
        }
        if (request.checkInAt() != null && request.checkOutAt() != null && !request.checkOutAt().isAfter(request.checkInAt())) {
            throw ApiException.badRequest("L'heure de départ doit être postérieure à l'heure d'arrivée");
        }
        String oldStatus = record.getStatus().name();
        Instant oldIn = record.getCheckInAt();
        Instant oldOut = record.getCheckOutAt();
        if (request.checkInAt() != null) {
            record.setCheckInAt(request.checkInAt());
        }
        if (request.checkOutAt() != null) {
            record.setCheckOutAt(request.checkOutAt());
        }
        if (record.getCheckInAt() != null && record.getCheckOutAt() != null && !record.getCheckOutAt().isAfter(record.getCheckInAt())) {
            throw ApiException.badRequest("L'heure de départ doit être postérieure à l'heure d'arrivée");
        }
        record.setLateMinutes(computeLateMinutes(record.getWorkDate(), record.getCheckInAt()));
        record.setEarlyLeaveMinutes(computeEarlyLeaveMinutes(record.getWorkDate(), record.getCheckOutAt()));
        record.setWorkedMinutes(computeWorkedMinutes(record.getCheckInAt(), record.getCheckOutAt()));
        record.setStatus(record.getCheckInAt() != null && record.getCheckOutAt() != null ? AttendanceStatus.PRESENT : AttendanceStatus.INCOMPLETE);
        record.setCorrected(true);
        recordRepository.save(record);

        AttendanceCorrection correction = new AttendanceCorrection();
        correction.setAttendanceId(record.getId());
        correction.setCorrectedBy(cu.id());
        correction.setOldCheckInAt(oldIn);
        correction.setOldCheckOutAt(oldOut);
        correction.setNewCheckInAt(record.getCheckInAt());
        correction.setNewCheckOutAt(record.getCheckOutAt());
        correction.setOldStatus(oldStatus);
        correction.setNewStatus(record.getStatus().name());
        correction.setReason(request.reason().trim());
        correctionRepository.save(correction);

        if (record.getStatus() == AttendanceStatus.PRESENT) {
            removeAutoUnjustifiedAbsences(record.getEmployeeId(), record.getWorkDate(), record.getWorkDate());
        }
        auditService.log("ATTENDANCE_CORRECTED", "AttendanceRecord", record.getId(),
                Map.of("checkInAt", String.valueOf(oldIn), "checkOutAt", String.valueOf(oldOut), "status", oldStatus, "reason", correction.getReason()),
                toAuditMap(record));
        Employee employee = employeeRepository.findById(record.getEmployeeId()).orElse(null);
        if (employee != null) {
            notificationService.notify(employee.getUserId(), "ATTENDANCE_CORRECTED", "Pointage corrigé",
                    "Votre pointage du " + record.getWorkDate() + " a été corrigé par le service RH. Motif : " + correction.getReason(),
                    "ATTENDANCE_RECORD", record.getId());
        }
        return toDto(record, employee == null ? "?" : employee.fullName());
    }

    @Transactional(readOnly = true)
    public List<CorrectionResponse> corrections(Long attendanceId) {
        if (!recordRepository.existsById(attendanceId)) {
            throw ApiException.notFound("Pointage introuvable");
        }
        List<AttendanceCorrection> corrections = correctionRepository.findByAttendanceIdOrderByCreatedAtDescIdDesc(attendanceId);
        Set<Long> userIds = corrections.stream().map(AttendanceCorrection::getCorrectedBy).collect(Collectors.toSet());
        Map<Long, String> emails = userRepository.findAllById(userIds).stream().collect(Collectors.toMap(User::getId, User::getEmail));
        return corrections.stream().map(c -> new CorrectionResponse(c.getId(), c.getAttendanceId(), c.getCorrectedBy(),
                emails.get(c.getCorrectedBy()), c.getOldCheckInAt(), c.getOldCheckOutAt(), c.getNewCheckInAt(), c.getNewCheckOutAt(),
                c.getOldStatus(), c.getNewStatus(), c.getReason(), c.getCreatedAt())).toList();
    }

    // =====================================================================
    // Clôture de journée et détection des absences (job quotidien)
    // =====================================================================

    /**
     * Clôture les pointages restés ouverts et crée les absences injustifiées automatiques des derniers jours.
     */
    @Transactional
    public void runDayClose() {
        LocalDate today = LocalDate.now(zone());
        List<AttendanceRecord> open = recordRepository.findByStatusAndWorkDateLessThanEqual(AttendanceStatus.OPEN, today);
        for (AttendanceRecord record : open) {
            record.setStatus(AttendanceStatus.INCOMPLETE);
            recordRepository.save(record);
            auditService.log("ATTENDANCE_AUTO_CLOSED", "AttendanceRecord", record.getId(), Map.of("status", "OPEN"), toAuditMap(record));
        }
        if (!settingsService.getBoolean("attendance.auto_absence_enabled", true)) {
            return;
        }
        Set<DayOfWeek> workingDays = settingsService.getWorkingDays();
        List<Employee> activeEmployees = employeeRepository.findByStatus(EmployeeStatus.ACTIVE);
        LocalDate start = today.minusDays(ABSENCE_LOOKBACK_DAYS);
        for (LocalDate date = start; !date.isAfter(today); date = date.plusDays(1)) {
            if (!workingDays.contains(date.getDayOfWeek()) || !workingDayCalculator.isWorkingDay(date)) {
                continue;
            }
            for (Employee employee : activeEmployees) {
                if (employee.getHireDate().isAfter(date)) {
                    continue;
                }
                if (employee.getEndDate() != null && employee.getEndDate().isBefore(date)) {
                    continue;
                }
                if (recordRepository.existsByEmployeeIdAndWorkDate(employee.getId(), date)) {
                    continue;
                }
                if (hasApprovedLeave(employee.getId(), date)) {
                    continue;
                }
                if (absenceRepository.existsByEmployeeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(employee.getId(), date, date)) {
                    continue;
                }
                Absence absence = new Absence();
                absence.setEmployeeId(employee.getId());
                absence.setStartDate(date);
                absence.setEndDate(date);
                absence.setType(AbsenceType.UNJUSTIFIED);
                absence.setSource(AbsenceSource.AUTO);
                absence.setReason("Absence non justifiée détectée automatiquement (aucun pointage ni congé approuvé)");
                absenceRepository.save(absence);
                auditService.log("ABSENCE_AUTO_CREATED", "Absence", absence.getId(), null,
                        Map.of("employeeId", employee.getId(), "date", date.toString(), "type", "UNJUSTIFIED"));
            }
        }
    }

    /**
     * Supprime les absences injustifiées automatiques qui chevauchent une période désormais couverte
     * (congé approuvé ou pointage corrigé). Les absences MANUAL ne sont jamais supprimées automatiquement.
     */
    @Transactional
    public int removeAutoUnjustifiedAbsences(Long employeeId, LocalDate start, LocalDate end) {
        return absenceRepository.deleteOverlapping(employeeId, AbsenceSource.AUTO, AbsenceType.UNJUSTIFIED, start, end);
    }

    // =====================================================================
    // Absences
    // =====================================================================

    @Transactional(readOnly = true)
    public List<AbsenceResponse> listMyAbsences(LocalDate from, LocalDate to) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        return filterAndMapAbsences(absenceRepository.findByEmployeeIdOrderByStartDateDesc(employee.getId()), from, to);
    }

    @Transactional(readOnly = true)
    public List<AbsenceResponse> listTeamAbsences(LocalDate from, LocalDate to) {
        Employee manager = teamAccessService.requireCurrentEmployee();
        List<Long> ids = teamAccessService.activeTeamIds(manager.getId());
        if (ids.isEmpty()) {
            return List.of();
        }
        return filterAndMapAbsences(absenceRepository.findByEmployeeIdInOrderByStartDateDesc(ids), from, to);
    }

    @Transactional(readOnly = true)
    public List<AbsenceResponse> listAllAbsences(Long employeeId, LocalDate from, LocalDate to) {
        List<Absence> absences = employeeId != null
                ? absenceRepository.findByEmployeeIdOrderByStartDateDesc(employeeId)
                : absenceRepository.findAllByOrderByStartDateDesc();
        return filterAndMapAbsences(absences, from, to);
    }

    @Transactional
    public AbsenceResponse createAbsence(AbsenceRequest request) {
        CurrentUser cu = CurrentUser.get();
        if (request.employeeId() == null) {
            throw ApiException.badRequest("L'employé est obligatoire");
        }
        Employee employee = teamAccessService.findEmployee(request.employeeId());
        if (request.endDate().isBefore(request.startDate())) {
            throw ApiException.badRequest("La date de fin doit être postérieure ou égale à la date de début");
        }
        Absence absence = new Absence();
        absence.setEmployeeId(employee.getId());
        absence.setStartDate(request.startDate());
        absence.setEndDate(request.endDate());
        absence.setType(request.type());
        absence.setSource(AbsenceSource.MANUAL);
        absence.setReason(request.reason().trim());
        absence.setRecordedBy(cu.id());
        absenceRepository.save(absence);
        if (request.type() == AbsenceType.JUSTIFIED) {
            removeAutoUnjustifiedAbsences(employee.getId(), request.startDate(), request.endDate());
        }
        auditService.log("ABSENCE_CREATED", "Absence", absence.getId(), null, toAuditMap(absence));
        notificationService.notify(employee.getUserId(), "ABSENCE_RECORDED", "Absence enregistrée",
                "Une absence (" + (request.type() == AbsenceType.JUSTIFIED ? "justifiée" : "injustifiée") + ") du " + request.startDate()
                        + " au " + request.endDate() + " a été enregistrée par le service RH.", "ABSENCE", absence.getId());
        return toDto(absence, employee.fullName());
    }

    @Transactional
    public AbsenceResponse updateAbsence(Long id, AbsenceRequest request) {
        Absence absence = absenceRepository.findById(id).orElseThrow(() -> ApiException.notFound("Absence introuvable"));
        if (request.endDate().isBefore(request.startDate())) {
            throw ApiException.badRequest("La date de fin doit être postérieure ou égale à la date de début");
        }
        Map<String, Object> old = toAuditMap(absence);
        absence.setStartDate(request.startDate());
        absence.setEndDate(request.endDate());
        absence.setType(request.type());
        absence.setReason(request.reason().trim());
        // Si les RH régularisent directement une absence dont la justification était en attente,
        // la demande est considérée comme acceptée pour rester cohérente.
        if (request.type() == AbsenceType.JUSTIFIED && absence.getJustificationStatus() == AbsenceJustificationStatus.PENDING) {
            absence.setJustificationStatus(AbsenceJustificationStatus.APPROVED);
            absence.setJustificationReviewedBy(CurrentUser.get().id());
            absence.setJustificationReviewedAt(Instant.now());
        }
        absenceRepository.save(absence);
        if (request.type() == AbsenceType.JUSTIFIED) {
            removeAutoUnjustifiedAbsences(absence.getEmployeeId(), request.startDate(), request.endDate());
        }
        auditService.log("ABSENCE_UPDATED", "Absence", absence.getId(), old, toAuditMap(absence));
        Employee employee = employeeRepository.findById(absence.getEmployeeId()).orElse(null);
        if (employee != null) {
            notificationService.notify(employee.getUserId(), "ABSENCE_UPDATED", "Absence mise à jour",
                    "Votre absence du " + absence.getStartDate() + " au " + absence.getEndDate() + " a été mise à jour ("
                            + (absence.getType() == AbsenceType.JUSTIFIED ? "justifiée" : "injustifiée") + ").", "ABSENCE", absence.getId());
        }
        return toDto(absence, employee == null ? "?" : employee.fullName());
    }

    // =====================================================================
    // Justification d'absence (employé → validation RH)
    // =====================================================================

    /**
     * L'employé soumet une justification pour une de ses absences injustifiées (sans pièce jointe).
     * L'absence reste injustifiée tant que le service RH ne l'a pas acceptée.
     */
    @Transactional
    public AbsenceResponse submitJustification(Long absenceId, JustificationRequest request) {
        return submitJustification(absenceId, request.reason(), null);
    }

    /**
     * L'employé soumet une justification avec un motif et une pièce jointe facultative
     * (PDF, image, Word ou ODT, 10 Mo max, type contrôlé par extension et signature binaire).
     */
    @Transactional
    public AbsenceResponse submitJustification(Long absenceId, String reason, MultipartFile file) {
        String cleanedReason = reason == null ? "" : reason.trim();
        if (cleanedReason.isEmpty()) {
            throw ApiException.badRequest("Le motif de justification est obligatoire");
        }
        if (cleanedReason.length() > 500) {
            throw ApiException.badRequest("Le motif de justification ne doit pas dépasser 500 caractères");
        }
        Employee employee = teamAccessService.requireCurrentEmployee();
        Absence absence = absenceRepository.findById(absenceId)
                .orElseThrow(() -> ApiException.notFound("Absence introuvable"));
        if (!absence.getEmployeeId().equals(employee.getId())) {
            throw ApiException.forbidden("Vous ne pouvez justifier que vos propres absences");
        }
        if (absence.getType() == AbsenceType.JUSTIFIED) {
            throw ApiException.unprocessable("Cette absence est déjà justifiée");
        }
        if (absence.getJustificationStatus() == AbsenceJustificationStatus.PENDING) {
            throw ApiException.conflict("Une demande de justification est déjà en attente de validation");
        }
        Map<String, Object> old = toAuditMap(absence);
        String previousKey = absence.getJustificationAttachmentKey();
        StoredAttachment uploaded = storeAttachment(absence.getId(), file);
        if (uploaded != null) {
            absence.setJustificationAttachmentKey(uploaded.key());
            absence.setJustificationAttachmentName(uploaded.fileName());
            absence.setJustificationAttachmentType(uploaded.contentType());
            absence.setJustificationAttachmentSize(uploaded.size());
        }
        absence.setJustificationStatus(AbsenceJustificationStatus.PENDING);
        absence.setJustificationReason(cleanedReason);
        absence.setJustificationSubmittedAt(Instant.now());
        absence.setJustificationReviewedBy(null);
        absence.setJustificationReviewedAt(null);
        absence.setJustificationReviewComment(null);
        absenceRepository.save(absence);
        if (uploaded != null && previousKey != null && !previousKey.equals(uploaded.key())) {
            fileStorageService.delete(previousKey);
        }
        auditService.log("ABSENCE_JUSTIFICATION_SUBMITTED", "Absence", absence.getId(), old, toAuditMap(absence));
        String attachmentNote = absence.getJustificationAttachmentName() == null
                ? "" : " (pièce jointe : " + absence.getJustificationAttachmentName() + ")";
        notificationService.notifyRole("HR_MANAGER", "ABSENCE_JUSTIFICATION_SUBMITTED", "Justification d'absence à examiner",
                employee.fullName() + " a justifié son absence du " + absence.getStartDate() + " au " + absence.getEndDate()
                        + " : " + absence.getJustificationReason() + attachmentNote, "ABSENCE", absence.getId());
        return toDto(absence, employee.fullName());
    }

    /**
     * Télécharge la pièce jointe d'une justification : réservé au propriétaire de l'absence
     * et aux rôles disposant de la permission absence:manage.
     */
    @Transactional(readOnly = true)
    public AttachmentFile downloadJustificationAttachment(Long absenceId) {
        CurrentUser cu = CurrentUser.get();
        Absence absence = absenceRepository.findById(absenceId)
                .orElseThrow(() -> ApiException.notFound("Absence introuvable"));
        boolean allowed = cu.hasPermission("absence:manage");
        if (!allowed) {
            Employee actor = employeeRepository.findByUserId(cu.id()).orElse(null);
            if (actor != null) {
                allowed = absence.getEmployeeId().equals(actor.getId())
                        || (cu.hasPermission("attendance:read:team")
                        && teamAccessService.isManagerOf(actor.getId(), absence.getEmployeeId()));
            }
        }
        if (!allowed) {
            throw ApiException.forbidden("Vous n'êtes pas autorisé à télécharger cette pièce jointe");
        }
        if (absence.getJustificationAttachmentKey() == null) {
            throw ApiException.notFound("Aucune pièce jointe pour cette justification");
        }
        byte[] content = fileStorageService.load(absence.getJustificationAttachmentKey());
        auditService.log("ABSENCE_JUSTIFICATION_ATTACHMENT_DOWNLOADED", "Absence", absence.getId(), null,
                Map.of("fileName", absence.getJustificationAttachmentName()));
        return new AttachmentFile(absence.getJustificationAttachmentName(),
                absence.getJustificationAttachmentType(), content);
    }

    public record AttachmentFile(String fileName, String contentType, byte[] content) {
    }

    private record StoredAttachment(String key, String fileName, String contentType, long size) {
    }

    private StoredAttachment storeAttachment(Long absenceId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > JUSTIFICATION_ATTACHMENT_MAX_BYTES) {
            throw ApiException.badRequest("La pièce jointe ne doit pas dépasser 10 Mo");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String fileName = original.replace('\\', '/');
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1).trim();
        if (fileName.isEmpty() || fileName.length() > 255) {
            throw ApiException.badRequest("Nom de fichier invalide (255 caractères maximum)");
        }
        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        String contentType = ATTACHMENT_TYPES.get(extension);
        if (contentType == null) {
            throw ApiException.badRequest("Format de pièce jointe non autorisé (PDF, image JPG/PNG/WEBP, Word DOC/DOCX ou ODT)");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw ApiException.badRequest("Impossible de lire la pièce jointe");
        }
        if (content.length == 0 || content.length > JUSTIFICATION_ATTACHMENT_MAX_BYTES) {
            throw ApiException.badRequest("La pièce jointe est vide ou dépasse 10 Mo");
        }
        if (!matchesSignature(extension, content)) {
            throw ApiException.badRequest("Le contenu du fichier ne correspond pas à son extension");
        }
        String key = "absences/" + absenceId + "/justification-" + UUID.randomUUID() + "." + extension;
        fileStorageService.store(key, content);
        return new StoredAttachment(key, fileName, contentType, content.length);
    }

    /** Vérifie la signature binaire (magic bytes) pour empêcher un fichier déguisé sous une extension autorisée. */
    private static boolean matchesSignature(String extension, byte[] content) {
        return switch (extension) {
            case "pdf" -> startsWith(content, new int[]{'%', 'P', 'D', 'F'});
            case "png" -> startsWith(content, new int[]{0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
            case "jpg", "jpeg" -> startsWith(content, new int[]{0xFF, 0xD8, 0xFF});
            case "webp" -> startsWith(content, new int[]{'R', 'I', 'F', 'F'})
                    && content.length >= 12 && content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P';
            case "docx", "odt" -> startsWith(content, new int[]{'P', 'K', 0x03, 0x04});
            case "doc" -> startsWith(content, new int[]{0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1});
            default -> false;
        };
    }

    private static boolean startsWith(byte[] content, int[] signature) {
        if (content.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((content[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** Accepte ou refuse une justification d'absence en attente (permission absence:manage). */
    @Transactional
    public AbsenceResponse reviewJustification(Long absenceId, boolean approve, JustificationReviewRequest request) {
        CurrentUser cu = CurrentUser.get();
        Absence absence = absenceRepository.findById(absenceId)
                .orElseThrow(() -> ApiException.notFound("Absence introuvable"));
        if (absence.getJustificationStatus() != AbsenceJustificationStatus.PENDING) {
            throw ApiException.conflict("Aucune justification en attente pour cette absence");
        }
        Map<String, Object> old = toAuditMap(absence);
        absence.setJustificationStatus(approve ? AbsenceJustificationStatus.APPROVED : AbsenceJustificationStatus.REJECTED);
        if (approve) {
            absence.setType(AbsenceType.JUSTIFIED);
        }
        String comment = request != null && request.comment() != null && !request.comment().isBlank()
                ? request.comment().trim() : null;
        absence.setJustificationReviewedBy(cu.id());
        absence.setJustificationReviewedAt(Instant.now());
        absence.setJustificationReviewComment(comment);
        absenceRepository.save(absence);
        auditService.log(approve ? "ABSENCE_JUSTIFICATION_APPROVED" : "ABSENCE_JUSTIFICATION_REJECTED",
                "Absence", absence.getId(), old, toAuditMap(absence));
        Employee employee = employeeRepository.findById(absence.getEmployeeId()).orElse(null);
        if (employee != null) {
            StringBuilder message = new StringBuilder("Votre justification d'absence du ")
                    .append(absence.getStartDate()).append(" au ").append(absence.getEndDate())
                    .append(approve ? " a été acceptée : l'absence est désormais justifiée." : " a été refusée.");
            if (!approve && comment != null) {
                message.append(" Motif : ").append(comment).append('.');
            }
            notificationService.notify(employee.getUserId(),
                    approve ? "ABSENCE_JUSTIFICATION_APPROVED" : "ABSENCE_JUSTIFICATION_REJECTED",
                    approve ? "Justification d'absence acceptée" : "Justification d'absence refusée",
                    message.toString(), "ABSENCE", absence.getId());
        }
        return toDto(absence, employee == null ? "?" : employee.fullName());
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private LocalDate defaultFrom(LocalDate from) {
        return from != null ? from : LocalDate.now(zone()).withDayOfMonth(1);
    }

    private LocalDate defaultTo(LocalDate to) {
        LocalDate today = LocalDate.now(zone());
        LocalDate end = to != null ? to : today;
        if (end.isBefore(defaultFrom(null))) {
            return today;
        }
        return end;
    }

    private List<AbsenceResponse> filterAndMapAbsences(List<Absence> absences, LocalDate from, LocalDate to) {
        List<Absence> filtered = absences.stream()
                .filter(a -> (from == null || !a.getEndDate().isBefore(from)) && (to == null || !a.getStartDate().isAfter(to)))
                .toList();
        Set<Long> employeeIds = filtered.stream().map(Absence::getEmployeeId).collect(Collectors.toSet());
        Map<Long, String> names = employeeRepository.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Employee::fullName));
        return filtered.stream().map(a -> toDto(a, names.getOrDefault(a.getEmployeeId(), "?"))).toList();
    }

    private List<AttendanceResponse> mapRecords(List<AttendanceRecord> records) {
        Set<Long> employeeIds = records.stream().map(AttendanceRecord::getEmployeeId).collect(Collectors.toSet());
        Map<Long, Employee> employees = employeeRepository.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Function.identity()));
        return records.stream().map(r -> {
            Employee e = employees.get(r.getEmployeeId());
            return toDto(r, e == null ? "?" : e.fullName());
        }).toList();
    }

    private static AttendanceResponse toDto(AttendanceRecord r, String employeeName) {
        return new AttendanceResponse(r.getId(), r.getEmployeeId(), employeeName, r.getWorkDate(), r.getCheckInAt(),
                r.getCheckOutAt(), r.getStatus(), r.getLateMinutes(), r.getEarlyLeaveMinutes(), r.getWorkedMinutes(), r.isCorrected());
    }

    private static AbsenceResponse toDto(Absence a, String employeeName) {
        return new AbsenceResponse(a.getId(), a.getEmployeeId(), employeeName, a.getStartDate(), a.getEndDate(), a.getType(),
                a.getSource(), a.getReason(), a.getRecordedBy(), a.getCreatedAt(), a.getJustificationStatus(),
                a.getJustificationReason(), a.getJustificationSubmittedAt(), a.getJustificationReviewedBy(),
                a.getJustificationReviewedAt(), a.getJustificationReviewComment(), a.getJustificationAttachmentName(),
                a.getJustificationAttachmentType(), a.getJustificationAttachmentSize());
    }

    private static Map<String, Object> toAuditMap(AttendanceRecord r) {
        return Map.of("employeeId", r.getEmployeeId(), "workDate", r.getWorkDate().toString(), "status", r.getStatus().name(),
                "lateMinutes", r.getLateMinutes(), "earlyLeaveMinutes", r.getEarlyLeaveMinutes());
    }

    private static Map<String, Object> toAuditMap(Absence a) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("employeeId", a.getEmployeeId());
        map.put("startDate", a.getStartDate().toString());
        map.put("endDate", a.getEndDate().toString());
        map.put("type", a.getType().name());
        map.put("source", a.getSource().name());
        map.put("reason", a.getReason());
        if (a.getJustificationStatus() != null) {
            map.put("justificationStatus", a.getJustificationStatus().name());
            map.put("justificationReason", a.getJustificationReason());
            if (a.getJustificationAttachmentName() != null) {
                map.put("justificationAttachmentName", a.getJustificationAttachmentName());
            }
        }
        return map;
    }
}
