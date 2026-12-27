package com.ems.document;

import com.ems.attendance.entity.AttendanceStatus;
import com.ems.attendance.repository.AbsenceRepository;
import com.ems.attendance.repository.AttendanceRecordRepository;
import com.ems.audit.AuditService;
import com.ems.common.PageResponse;
import com.ems.common.exception.ApiException;
import com.ems.document.DocumentDtos.AdministrativeDocumentResponse;
import com.ems.document.DocumentDtos.CreateDocumentRequest;
import com.ems.document.DocumentDtos.DocumentRequestResponse;
import com.ems.document.DocumentDtos.DocumentTypeResponse;
import com.ems.document.entity.AdministrativeDocument;
import com.ems.document.entity.DocumentRequest;
import com.ems.document.entity.DocumentStatus;
import com.ems.document.entity.DocumentType;
import com.ems.document.repository.AdministrativeDocumentRepository;
import com.ems.document.repository.DocumentRequestRepository;
import com.ems.document.repository.DocumentTypeRepository;
import com.ems.document.storage.FileStorageService;
import com.ems.employee.TeamAccessService;
import com.ems.employee.entity.Employee;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.notification.NotificationService;
import com.ems.organization.entity.Department;
import com.ems.organization.entity.Position;
import com.ems.organization.repository.DepartmentRepository;
import com.ems.organization.repository.PositionRepository;
import com.ems.security.CurrentUser;
import com.ems.security.RefreshTokenService;
import com.ems.settings.SettingsService;
import com.ems.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DocumentService {

    private final DocumentTypeRepository typeRepository;
    private final DocumentRequestRepository requestRepository;
    private final AdministrativeDocumentRepository documentRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final PositionRepository positionRepository;
    private final UserRepository userRepository;
    private final AttendanceRecordRepository attendanceRecordRepository;
    private final AbsenceRepository absenceRepository;
    private final FileStorageService fileStorageService;
    private final PdfService pdfService;
    private final SettingsService settingsService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final TeamAccessService teamAccessService;

    public DocumentService(DocumentTypeRepository typeRepository, DocumentRequestRepository requestRepository,
                           AdministrativeDocumentRepository documentRepository, EmployeeRepository employeeRepository,
                           DepartmentRepository departmentRepository, PositionRepository positionRepository,
                           UserRepository userRepository, AttendanceRecordRepository attendanceRecordRepository,
                           AbsenceRepository absenceRepository, FileStorageService fileStorageService,
                           PdfService pdfService, SettingsService settingsService, NotificationService notificationService,
                           AuditService auditService, TeamAccessService teamAccessService) {
        this.typeRepository = typeRepository;
        this.requestRepository = requestRepository;
        this.documentRepository = documentRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.positionRepository = positionRepository;
        this.userRepository = userRepository;
        this.attendanceRecordRepository = attendanceRecordRepository;
        this.absenceRepository = absenceRepository;
        this.fileStorageService = fileStorageService;
        this.pdfService = pdfService;
        this.settingsService = settingsService;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.teamAccessService = teamAccessService;
    }

    public record DownloadFile(String fileName, String mimeType, byte[] content) {
    }

    private LocalDate today() {
        return LocalDate.now(settingsService.zone());
    }

    @Transactional(readOnly = true)
    public List<DocumentTypeResponse> listTypes() {
        return typeRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(t -> new DocumentTypeResponse(t.getId(), t.getCode(), t.getName(), t.getDescription(), t.isRequiresArchivedEmployee()))
                .toList();
    }

    @Transactional
    public DocumentRequestResponse submit(CreateDocumentRequest request) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        DocumentType type = typeRepository.findById(request.documentTypeId())
                .orElseThrow(() -> ApiException.notFound("Type de document introuvable"));
        if (!type.isActive()) {
            throw ApiException.unprocessable("Ce type de document n'est pas disponible");
        }
        if (type.isRequiresArchivedEmployee() && employee.getStatus() != EmployeeStatus.ARCHIVED) {
            throw ApiException.unprocessable("Le certificat de travail ne peut être demandé qu'après la fin du contrat (employé archivé)");
        }
        if (requestRepository.existsByEmployeeIdAndDocumentTypeIdAndStatus(employee.getId(), type.getId(), DocumentStatus.PENDING)) {
            throw ApiException.conflict("Une demande pour ce type de document est déjà en attente de traitement");
        }
        DocumentRequest entity = new DocumentRequest();
        entity.setEmployeeId(employee.getId());
        entity.setDocumentTypeId(type.getId());
        entity.setStatus(DocumentStatus.PENDING);
        entity.setPurpose(trimToNull(request.purpose()));
        entity.setAddressedTo(trimToNull(request.addressedTo()));
        if ("ATTENDANCE_CERTIFICATE".equals(type.getCode())) {
            if (request.attendanceFrom() == null || request.attendanceTo() == null) {
                throw ApiException.unprocessable("La période (du / au) est obligatoire pour une attestation de présence");
            }
            if (request.attendanceTo().isBefore(request.attendanceFrom())) {
                throw ApiException.badRequest("La date de fin de période doit être postérieure ou égale à la date de début");
            }
            if (request.attendanceTo().isAfter(today())) {
                throw ApiException.unprocessable("La période ne peut pas se terminer dans le futur");
            }
            entity.setAttendanceFrom(request.attendanceFrom());
            entity.setAttendanceTo(request.attendanceTo());
        }
        requestRepository.save(entity);
        auditService.log("DOCUMENT_REQUESTED", "DocumentRequest", entity.getId(), null, toAuditMap(entity));
        notificationService.notifyRole("HR_MANAGER", "DOCUMENT_REQUESTED", "Nouvelle demande de document",
                employee.fullName() + " a demandé : " + type.getName() + ".", "DOCUMENT_REQUEST", entity.getId());
        return mapRequests(List.of(entity)).getFirst();
    }

    @Transactional(readOnly = true)
    public PageResponse<DocumentRequestResponse> listMine(int page, int size) {
        Employee employee = teamAccessService.requireCurrentEmployee();
        Page<DocumentRequest> result = requestRepository.findByEmployeeIdOrderByCreatedAtDesc(employee.getId(), PageRequest.of(page, size));
        return new PageResponse<>(mapRequests(result.getContent()), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PageResponse<DocumentRequestResponse> listAll(DocumentStatus status, int page, int size) {
        Specification<DocumentRequest> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) {
                p.add(cb.equal(root.get("status"), status));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Page<DocumentRequest> result = requestRepository.findAll(spec, PageRequest.of(page, size, Sort.by("createdAt").descending()));
        return new PageResponse<>(mapRequests(result.getContent()), result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DocumentRequestResponse get(Long id) {
        DocumentRequest request = findRequest(id);
        CurrentUser cu = CurrentUser.get();
        Employee employee = teamAccessService.findEmployee(request.getEmployeeId());
        if (!cu.hasPermission("document:read:all") && !employee.getUserId().equals(cu.id())) {
            throw ApiException.forbidden("Vous n'êtes pas autorisé à consulter cette demande");
        }
        return mapRequests(List.of(request)).getFirst();
    }

    @Transactional
    public DocumentRequestResponse approve(Long id, String comment) {
        CurrentUser cu = CurrentUser.get();
        DocumentRequest request = findRequest(id);
        if (request.getStatus() != DocumentStatus.PENDING) {
            throw ApiException.conflict("Cette demande a déjà été traitée");
        }
        DocumentType type = typeRepository.findById(request.getDocumentTypeId())
                .orElseThrow(() -> ApiException.notFound("Type de document introuvable"));
        Employee employee = teamAccessService.findEmployee(request.getEmployeeId());
        if (type.isRequiresArchivedEmployee() && employee.getStatus() != EmployeeStatus.ARCHIVED) {
            throw ApiException.unprocessable("Le certificat de travail exige un employé archivé");
        }
        int year = LocalDate.now(ZoneId.of(settingsService.get("app.timezone", "Africa/Casablanca"))).getYear();
        String reference = nextReference(type, year);
        String email = userRepository.findById(employee.getUserId()).map(u -> u.getEmail()).orElse("");
        String departmentName = departmentRepository.findById(employee.getDepartmentId()).map(Department::getName).orElse("-");
        String positionName = positionRepository.findById(employee.getPositionId()).map(Position::getTitle).orElse("-");
        String managerName = employee.getManagerId() == null ? null : employeeRepository.findById(employee.getManagerId()).map(Employee::fullName).orElse(null);

        int presentDays = 0;
        int absentDays = 0;
        if (request.getAttendanceFrom() != null && request.getAttendanceTo() != null) {
            presentDays = (int) attendanceRecordRepository.findByEmployeeIdAndWorkDateBetween(employee.getId(), request.getAttendanceFrom(), request.getAttendanceTo())
                    .stream().filter(r -> r.getStatus() == AttendanceStatus.PRESENT).count();
            absentDays = absenceRepository.findByEmployeeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                    employee.getId(), request.getAttendanceTo(), request.getAttendanceFrom()).size();
        }
        PdfService.PdfContext ctx = new PdfService.PdfContext(employee, email, departmentName, positionName,
                settingsService.get("company.name", "Mon Entreprise"), settingsService.get("company.address", ""),
                settingsService.get("company.city", ""), settingsService.get("company.phone", ""),
                settingsService.get("company.email", ""), settingsService.get("company.currency", "MAD"),
                managerName, presentDays, absentDays);
        byte[] pdf = pdfService.generate(type, request, reference, ctx);

        String storageKey = "documents/" + year + "/" + reference + ".pdf";
        fileStorageService.store(storageKey, pdf);
        AdministrativeDocument document = new AdministrativeDocument();
        document.setDocumentRequestId(request.getId());
        document.setReferenceNumber(reference);
        document.setFileName(reference + ".pdf");
        document.setStorageKey(storageKey);
        document.setMimeType("application/pdf");
        document.setFileSize((long) pdf.length);
        document.setSha256Hash(RefreshTokenService.sha256(pdf));
        document.setGeneratedBy(cu.id());
        documentRepository.save(document);

        request.setStatus(DocumentStatus.APPROVED);
        request.setProcessedBy(cu.id());
        request.setProcessedAt(Instant.now());
        request.setDecisionComment(trimToNull(comment));
        requestRepository.save(request);
        auditService.log("DOCUMENT_APPROVED", "DocumentRequest", request.getId(), Map.of("status", "PENDING"),
                Map.of("status", "APPROVED", "reference", reference));
        notificationService.notify(employee.getUserId(), "DOCUMENT_APPROVED", "Document disponible",
                "Votre demande de " + type.getName() + " a été approuvée. Référence : " + reference + ". Vous pouvez la télécharger.",
                "DOCUMENT_REQUEST", request.getId());
        return mapRequests(List.of(request)).getFirst();
    }

    @Transactional
    public DocumentRequestResponse reject(Long id, String comment) {
        CurrentUser cu = CurrentUser.get();
        DocumentRequest request = findRequest(id);
        if (request.getStatus() != DocumentStatus.PENDING) {
            throw ApiException.conflict("Cette demande a déjà été traitée");
        }
        DocumentType type = typeRepository.findById(request.getDocumentTypeId()).orElse(null);
        Employee employee = teamAccessService.findEmployee(request.getEmployeeId());
        request.setStatus(DocumentStatus.REJECTED);
        request.setProcessedBy(cu.id());
        request.setProcessedAt(Instant.now());
        request.setDecisionComment(trimToNull(comment));
        requestRepository.save(request);
        auditService.log("DOCUMENT_REJECTED", "DocumentRequest", request.getId(), Map.of("status", "PENDING"),
                Map.of("status", "REJECTED", "comment", String.valueOf(request.getDecisionComment())));
        notificationService.notify(employee.getUserId(), "DOCUMENT_REJECTED", "Demande de document refusée",
                "Votre demande de " + (type == null ? "document" : type.getName()) + " a été refusée."
                        + (request.getDecisionComment() == null ? "" : " Motif : " + request.getDecisionComment()),
                "DOCUMENT_REQUEST", request.getId());
        return mapRequests(List.of(request)).getFirst();
    }

    @Transactional
    public DocumentRequestResponse cancel(Long id) {
        CurrentUser cu = CurrentUser.get();
        DocumentRequest request = findRequest(id);
        Employee employee = teamAccessService.findEmployee(request.getEmployeeId());
        if (!employee.getUserId().equals(cu.id())) {
            throw ApiException.forbidden("Vous ne pouvez annuler que vos propres demandes");
        }
        if (request.getStatus() != DocumentStatus.PENDING) {
            throw ApiException.conflict("Seule une demande en attente peut être annulée");
        }
        request.setStatus(DocumentStatus.CANCELLED);
        requestRepository.save(request);
        auditService.log("DOCUMENT_CANCELLED", "DocumentRequest", request.getId(), Map.of("status", "PENDING"), Map.of("status", "CANCELLED"));
        return mapRequests(List.of(request)).getFirst();
    }

    @Transactional(readOnly = true)
    public DownloadFile download(Long documentId) {
        CurrentUser cu = CurrentUser.get();
        AdministrativeDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> ApiException.notFound("Document introuvable"));
        DocumentRequest request = findRequest(document.getDocumentRequestId());
        Employee employee = teamAccessService.findEmployee(request.getEmployeeId());
        if (!cu.hasPermission("document:read:all") && !employee.getUserId().equals(cu.id())) {
            throw ApiException.forbidden("Vous n'êtes pas autorisé à télécharger ce document");
        }
        byte[] content = fileStorageService.load(document.getStorageKey());
        auditService.log("DOCUMENT_DOWNLOADED", "AdministrativeDocument", document.getId(), null,
                Map.of("reference", document.getReferenceNumber(), "fileName", document.getFileName()));
        return new DownloadFile(document.getFileName(), document.getMimeType(), content);
    }

    private String nextReference(DocumentType type, int year) {
        String prefix = "DOC-" + type.getCode() + "-" + year + "-";
        long sequence = documentRepository.countByReferenceNumberStartingWith(prefix) + 1;
        String reference = prefix + String.format("%04d", sequence);
        while (documentRepository.existsByReferenceNumber(reference)) {
            sequence++;
            reference = prefix + String.format("%04d", sequence);
        }
        return reference;
    }

    private DocumentRequest findRequest(Long id) {
        return requestRepository.findById(id).orElseThrow(() -> ApiException.notFound("Demande de document introuvable"));
    }

    private List<DocumentRequestResponse> mapRequests(List<DocumentRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Set<Long> employeeIds = requests.stream().map(DocumentRequest::getEmployeeId).collect(Collectors.toSet());
        Set<Long> typeIds = requests.stream().map(DocumentRequest::getDocumentTypeId).collect(Collectors.toSet());
        List<Long> requestIds = requests.stream().map(DocumentRequest::getId).toList();
        Map<Long, Employee> employees = employeeRepository.findAllById(employeeIds).stream().collect(Collectors.toMap(Employee::getId, Function.identity()));
        Map<Long, DocumentType> types = typeRepository.findAllById(typeIds).stream().collect(Collectors.toMap(DocumentType::getId, Function.identity()));
        Map<Long, AdministrativeDocument> documents = documentRepository.findByDocumentRequestIdIn(requestIds).stream()
                .collect(Collectors.toMap(AdministrativeDocument::getDocumentRequestId, Function.identity()));
        return requests.stream().map(r -> {
            Employee e = employees.get(r.getEmployeeId());
            DocumentType t = types.get(r.getDocumentTypeId());
            AdministrativeDocument d = documents.get(r.getId());
            AdministrativeDocumentResponse docDto = d == null ? null : new AdministrativeDocumentResponse(d.getId(), d.getReferenceNumber(),
                    d.getFileName(), d.getFileSize(), d.getGeneratedAt());
            return new DocumentRequestResponse(r.getId(), r.getEmployeeId(), e == null ? "?" : e.fullName(), r.getDocumentTypeId(),
                    t == null ? "?" : t.getCode(), t == null ? "?" : t.getName(), r.getStatus(), r.getPurpose(), r.getAddressedTo(),
                    r.getAttendanceFrom(), r.getAttendanceTo(), r.getProcessedBy(), r.getProcessedAt(), r.getDecisionComment(), r.getCreatedAt(), docDto);
        }).toList();
    }

    private static Map<String, Object> toAuditMap(DocumentRequest r) {
        return Map.of("employeeId", r.getEmployeeId(), "documentTypeId", r.getDocumentTypeId(), "status", r.getStatus().name());
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
