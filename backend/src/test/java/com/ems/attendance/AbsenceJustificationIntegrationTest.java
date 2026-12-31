package com.ems.attendance;

import com.ems.attendance.AttendanceDtos.AbsenceResponse;
import com.ems.attendance.AttendanceDtos.JustificationRequest;
import com.ems.attendance.AttendanceDtos.JustificationReviewRequest;
import com.ems.attendance.entity.Absence;
import com.ems.attendance.entity.AbsenceJustificationStatus;
import com.ems.attendance.entity.AbsenceSource;
import com.ems.attendance.entity.AbsenceType;
import com.ems.attendance.repository.AbsenceRepository;
import com.ems.common.exception.ApiException;
import com.ems.document.storage.FileStorageService;
import com.ems.employee.entity.Employee;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.security.JwtService;
import com.ems.security.UserPrincipal;
import com.ems.user.entity.User;
import com.ems.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test d'intégration de la justification d'absence : soumission par l'employé,
 * puis acceptation ou refus par le service RH (PostgreSQL réel, rollback par test).
 */
@SpringBootTest(properties = {
        "app.bootstrap.demo-data=true",
        "app.jobs.enabled=false",
        "app.storage.path=${java.io.tmpdir}/ems-test-storage"
})
@Transactional
@DisplayName("Justification d'absence — intégration Spring + PostgreSQL")
class AbsenceJustificationIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2027, 5, 10);

    @Autowired
    private AttendanceService attendanceService;
    @Autowired
    private AbsenceRepository absenceRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private FileStorageService fileStorageService;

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

    private Absence createAbsence(Long employeeId, AbsenceType type, String reason) {
        Absence absence = new Absence();
        absence.setEmployeeId(employeeId);
        absence.setStartDate(DAY);
        absence.setEndDate(DAY);
        absence.setType(type);
        absence.setSource(AbsenceSource.MANUAL);
        absence.setReason(reason);
        return absenceRepository.saveAndFlush(absence);
    }

    private static int statusOf(Throwable error) {
        return ((ApiException) error).getStatus().value();
    }

    @Test
    @DisplayName("soumission par l'employé → validation RH : l'absence devient justifiée")
    void submitThenApprove() {
        Employee employee = employeeOf("employe2@ems.local");
        Absence absence = createAbsence(employee.getId(), AbsenceType.UNJUSTIFIED, "Absence non signalée");

        authenticateAs("employe2@ems.local");
        AbsenceResponse submitted = attendanceService.submitJustification(
                absence.getId(), new JustificationRequest("Certificat médical remis au service RH"));
        assertThat(submitted.justificationStatus()).isEqualTo(AbsenceJustificationStatus.PENDING);
        assertThat(submitted.justificationReason()).isEqualTo("Certificat médical remis au service RH");
        assertThat(submitted.justificationSubmittedAt()).isNotNull();
        assertThat(submitted.type()).isEqualTo(AbsenceType.UNJUSTIFIED);

        // Une seconde demande tant que la première est en attente est refusée (409).
        assertThatThrownBy(() -> attendanceService.submitJustification(
                absence.getId(), new JustificationRequest("Doublon")))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(409);

        // Un autre employé ne peut pas justifier cette absence (403).
        authenticateAs("employe3@ems.local");
        assertThatThrownBy(() -> attendanceService.submitJustification(
                absence.getId(), new JustificationRequest("Tentative d'un autre employé")))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(403);

        authenticateAs("rh@ems.local");
        AbsenceResponse approved = attendanceService.reviewJustification(
                absence.getId(), true, new JustificationReviewRequest("Justificatif accepté"));
        assertThat(approved.justificationStatus()).isEqualTo(AbsenceJustificationStatus.APPROVED);
        assertThat(approved.type()).isEqualTo(AbsenceType.JUSTIFIED);
        assertThat(approved.justificationReviewedBy()).isNotNull();
        assertThat(approved.justificationReviewedAt()).isNotNull();
        assertThat(approved.justificationReviewComment()).isEqualTo("Justificatif accepté");

        // Une justification déjà traitée ne peut pas être traitée une seconde fois (409).
        assertThatThrownBy(() -> attendanceService.reviewJustification(
                absence.getId(), false, new JustificationReviewRequest("Trop tard")))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(409);
    }

    @Test
    @DisplayName("refus RH motivé puis nouvelle soumission possible ; absence déjà justifiée refusée (422)")
    void rejectThenResubmit() {
        Employee employee = employeeOf("employe2@ems.local");
        Absence absence = createAbsence(employee.getId(), AbsenceType.UNJUSTIFIED, "Absence non signalée");

        authenticateAs("employe2@ems.local");
        attendanceService.submitJustification(absence.getId(), new JustificationRequest("Rendez-vous personnel"));

        authenticateAs("rh@ems.local");
        AbsenceResponse rejected = attendanceService.reviewJustification(
                absence.getId(), false, new JustificationReviewRequest("Justificatif illisible"));
        assertThat(rejected.justificationStatus()).isEqualTo(AbsenceJustificationStatus.REJECTED);
        assertThat(rejected.type()).isEqualTo(AbsenceType.UNJUSTIFIED);
        assertThat(rejected.justificationReviewComment()).isEqualTo("Justificatif illisible");

        // L'employé peut soumettre une nouvelle justification après un refus.
        authenticateAs("employe2@ems.local");
        AbsenceResponse resubmitted = attendanceService.submitJustification(
                absence.getId(), new JustificationRequest("Certificat médical lisible"));
        assertThat(resubmitted.justificationStatus()).isEqualTo(AbsenceJustificationStatus.PENDING);
        assertThat(resubmitted.justificationReason()).isEqualTo("Certificat médical lisible");
        assertThat(resubmitted.justificationReviewComment()).isNull();
        assertThat(resubmitted.justificationReviewedBy()).isNull();

        // Une absence déjà justifiée ne peut pas être justifiée à nouveau (422).
        Absence alreadyJustified = createAbsence(employee.getId(), AbsenceType.JUSTIFIED, "Absence autorisée");
        assertThatThrownBy(() -> attendanceService.submitJustification(
                alreadyJustified.getId(), new JustificationRequest("Inutile")))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(422);
    }

    @Test
    @DisplayName("pièce jointe PDF : stockage, téléchargement (propriétaire, RH, 403 autre employé), remplacement après refus")
    void attachmentLifecycle() {
        Employee employee = employeeOf("employe2@ems.local");
        Absence absence = createAbsence(employee.getId(), AbsenceType.UNJUSTIFIED, "Absence non signalée");
        byte[] pdf = "%PDF-1.4\n% certificat médical".getBytes(StandardCharsets.UTF_8);

        authenticateAs("employe2@ems.local");
        AbsenceResponse submitted = attendanceService.submitJustification(absence.getId(), "Arrêt maladie",
                new MockMultipartFile("file", "C:\\fakepath\\certificat.pdf", "application/pdf", pdf));
        assertThat(submitted.justificationAttachmentName()).isEqualTo("certificat.pdf");
        assertThat(submitted.justificationAttachmentType()).isEqualTo("application/pdf");
        assertThat(submitted.justificationAttachmentSize()).isEqualTo((long) pdf.length);
        assertThat(submitted.justificationStatus()).isEqualTo(AbsenceJustificationStatus.PENDING);
        String firstKey = absenceRepository.findById(absence.getId()).orElseThrow().getJustificationAttachmentKey();
        assertThat(firstKey).startsWith("absences/").endsWith(".pdf");

        // Le propriétaire télécharge son justificatif.
        AttendanceService.AttachmentFile own = attendanceService.downloadJustificationAttachment(absence.getId());
        assertThat(own.fileName()).isEqualTo("certificat.pdf");
        assertThat(own.contentType()).isEqualTo("application/pdf");
        assertThat(own.content()).isEqualTo(pdf);

        // Un autre employé est refusé (403).
        authenticateAs("employe3@ems.local");
        assertThatThrownBy(() -> attendanceService.downloadJustificationAttachment(absence.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(403);

        // Le manager de l'équipe (sans absence:manage) peut consulter la pièce jointe de son subordonné.
        authenticateAs("manager@ems.local");
        assertThat(attendanceService.downloadJustificationAttachment(absence.getId()).content()).isEqualTo(pdf);

        // Un manager d'une autre équipe est refusé (403).
        authenticateAs("manager2@ems.local");
        assertThatThrownBy(() -> attendanceService.downloadJustificationAttachment(absence.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(403);

        // Le service RH peut consulter la pièce jointe et refuser la justification.
        authenticateAs("rh@ems.local");
        assertThat(attendanceService.downloadJustificationAttachment(absence.getId()).content()).isEqualTo(pdf);
        attendanceService.reviewJustification(absence.getId(), false, new JustificationReviewRequest("Document illisible"));

        // Après refus, une nouvelle soumission avec un fichier Word remplace l'ancienne pièce jointe.
        authenticateAs("employe2@ems.local");
        byte[] docx = new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x06, 0x00};
        AbsenceResponse resubmitted = attendanceService.submitJustification(absence.getId(), "Certificat lisible",
                new MockMultipartFile("file", "certificat.docx", "application/octet-stream", docx));
        assertThat(resubmitted.justificationAttachmentName()).isEqualTo("certificat.docx");
        assertThat(resubmitted.justificationAttachmentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertThat(resubmitted.justificationAttachmentSize()).isEqualTo((long) docx.length);
        assertThat(resubmitted.justificationReviewComment()).isNull();

        // L'ancien fichier est supprimé du stockage, le nouveau est lisible.
        assertThatThrownBy(() -> fileStorageService.load(firstKey))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(404);
        String secondKey = absenceRepository.findById(absence.getId()).orElseThrow().getJustificationAttachmentKey();
        assertThat(fileStorageService.load(secondKey)).isEqualTo(docx);
        fileStorageService.delete(secondKey);
    }

    @Test
    @DisplayName("pièce jointe : format refusé, contenu incohérent, motif vide ou absent (400), fichier vide ignoré")
    void attachmentValidation() {
        Employee employee = employeeOf("employe2@ems.local");
        Absence absence = createAbsence(employee.getId(), AbsenceType.UNJUSTIFIED, "Absence non signalée");
        authenticateAs("employe2@ems.local");

        // Extension non autorisée.
        assertThatThrownBy(() -> attendanceService.submitJustification(absence.getId(), "Test",
                new MockMultipartFile("file", "programme.exe", "application/octet-stream", new byte[]{1, 2, 3})))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(400);

        // Extension PDF mais contenu HTML déguisé : refusé par le contrôle de signature.
        assertThatThrownBy(() -> attendanceService.submitJustification(absence.getId(), "Test",
                new MockMultipartFile("file", "faux.pdf", "application/pdf", "<html>non</html>".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(400);

        // Motif absent ou vide refusé.
        assertThatThrownBy(() -> attendanceService.submitJustification(absence.getId(), "   ", null))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(400);

        // Un fichier vide est ignoré : la justification est enregistrée sans pièce jointe.
        AbsenceResponse noFile = attendanceService.submitJustification(absence.getId(), "Sans pièce jointe",
                new MockMultipartFile("file", "vide.pdf", "application/pdf", new byte[0]));
        assertThat(noFile.justificationStatus()).isEqualTo(AbsenceJustificationStatus.PENDING);
        assertThat(noFile.justificationAttachmentName()).isNull();

        // Téléchargement demandé alors qu'aucune pièce jointe n'existe : 404.
        authenticateAs("rh@ems.local");
        assertThatThrownBy(() -> attendanceService.downloadJustificationAttachment(absence.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(AbsenceJustificationIntegrationTest::statusOf)
                .isEqualTo(404);
    }
}
