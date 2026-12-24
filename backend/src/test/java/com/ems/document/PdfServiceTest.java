package com.ems.document;

import com.ems.document.entity.DocumentRequest;
import com.ems.document.entity.DocumentType;
import com.ems.employee.entity.Employee;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DisplayName("PdfService — génération des documents administratifs OpenPDF")
class PdfServiceTest {

    private final PdfService pdfService = new PdfService();

    private static Employee employee() {
        Employee e = new Employee();
        e.setEmployeeNumber("EMP-0001");
        e.setFirstName("Amina");
        e.setLastName("Ben Salah");
        e.setDateOfBirth(LocalDate.of(1992, 4, 18));
        e.setPlaceOfBirth("Tunis");
        e.setHireDate(LocalDate.of(2022, 9, 1));
        e.setEndDate(LocalDate.of(2026, 12, 31));
        e.setBaseSalary(new BigDecimal("2450.50"));
        return e;
    }

    private static PdfService.PdfContext context() {
        return new PdfService.PdfContext(
                employee(), "amina.bensalah@entreprise.tn", "Informatique", "Développeuse full-stack",
                "Mon Entreprise", "12 rue de l'Innovation", "Tunis", "+216 00 000 000", "contact@monentreprise.tn",
                "TND", "Karim Trabelsi", 20, 1);
    }

    private static DocumentType type(String code, String name) {
        DocumentType t = new DocumentType();
        t.setCode(code);
        t.setName(name);
        t.setDescription("Type de test");
        t.setRequiresArchivedEmployee("EMPLOYMENT_CERTIFICATE".equals(code));
        return t;
    }

    private static DocumentRequest request() {
        DocumentRequest r = new DocumentRequest();
        r.setPurpose("Dossier bancaire");
        r.setAddressedTo("Agence bancaire XYZ");
        r.setAttendanceFrom(LocalDate.of(2026, 1, 1));
        r.setAttendanceTo(LocalDate.of(2026, 6, 30));
        return r;
    }

    @Test
    @DisplayName("génère un PDF valide (%PDF … %%EOF) pour chaque type de document")
    void generatesValidPdfForEveryDocumentType() {
        String[][] types = {
                {"WORK_CERTIFICATE", "Attestation de travail"},
                {"SALARY_CERTIFICATE", "Attestation de salaire"},
                {"ATTENDANCE_CERTIFICATE", "Attestation de présence"},
                {"EMPLOYMENT_CERTIFICATE", "Certificat de travail"},
        };
        for (String[] entry : types) {
            byte[] pdf = pdfService.generate(type(entry[0], entry[1]), request(), "DOC-" + entry[0] + "-2026-0001", context());
            assertThat(pdf).as("PDF pour %s", entry[0]).hasSizeGreaterThan(1500);
            String header = new String(pdf, 0, 5, StandardCharsets.US_ASCII);
            String trailer = new String(pdf, Math.max(0, pdf.length - 64), Math.min(64, pdf.length), StandardCharsets.US_ASCII);
            assertThat(header).as("en-tête PDF %s", entry[0]).isEqualTo("%PDF-");
            assertThat(trailer).as("fin de fichier PDF %s", entry[0]).contains("%%EOF");
        }
    }

    @Test
    @DisplayName("tolère un objet et un destinataire absents, un salaire nul et une période absente")
    void handlesOptionalFieldsGracefully() {
        DocumentRequest minimal = new DocumentRequest();
        PdfService.PdfContext ctx = new PdfService.PdfContext(
                employee(), null, "Informatique", "Développeuse",
                "Mon Entreprise", null, "Tunis", null, null, "TND", null, 0, 0);
        Employee noSalary = employee();
        noSalary.setBaseSalary(null);
        noSalary.setEndDate(null);
        noSalary.setDateOfBirth(null);
        noSalary.setPlaceOfBirth(null);
        PdfService.PdfContext ctxNoSalary = new PdfService.PdfContext(
                noSalary, null, "Informatique", "Développeuse",
                "Mon Entreprise", null, "Tunis", null, null, "TND", null, 0, 0);

        assertThatCode(() -> pdfService.generate(type("SALARY_CERTIFICATE", "Attestation de salaire"), minimal, "DOC-S-2026-0001", ctxNoSalary))
                .doesNotThrowAnyException();
        assertThatCode(() -> pdfService.generate(type("ATTENDANCE_CERTIFICATE", "Attestation de présence"), minimal, "DOC-A-2026-0001", ctx))
                .doesNotThrowAnyException();
        assertThatCode(() -> pdfService.generate(type("EMPLOYMENT_CERTIFICATE", "Certificat de travail"), minimal, "DOC-E-2026-0001", ctx))
                .doesNotThrowAnyException();
        assertThatCode(() -> pdfService.generate(type("UNKNOWN_TYPE", "Autre document"), minimal, "DOC-U-2026-0001", ctx))
                .doesNotThrowAnyException();
    }
}
