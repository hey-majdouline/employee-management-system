package com.ems.document;

import com.ems.document.entity.DocumentRequest;
import com.ems.document.entity.DocumentType;
import com.ems.employee.entity.Employee;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Génération des attestations PDF (OpenPDF). Un modèle par type de document.
 */
@Service
public class PdfService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRENCH);
    private static final Color DARK = new Color(28, 37, 54);
    private static final Color MUTED = new Color(100, 110, 125);
    private static final Color ACCENT = new Color(30, 64, 175);

    public record PdfContext(Employee employee, String email, String departmentName, String positionName,
                             String companyName, String companyAddress, String companyCity, String companyPhone,
                             String companyEmail, String currency, String managerName, int presentDays, int absentDays) {
    }

    public byte[] generate(DocumentType type, DocumentRequest request, String reference, PdfContext ctx) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 56, 56, 56, 48);
            PdfWriter.getInstance(document, out);
            document.addTitle(type.getName() + " - " + ctx.employee().fullName());
            document.addAuthor(ctx.companyName());
            document.addSubject(reference);
            document.open();

            // En-tête entreprise
            Paragraph company = new Paragraph(ctx.companyName(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, Font.NORMAL, ACCENT));
            company.setAlignment(Element.ALIGN_CENTER);
            company.setSpacingAfter(4);
            document.add(company);
            String addressLine = joinNonBlank(ctx.companyAddress(), ctx.companyCity());
            Paragraph companyInfo = new Paragraph(joinNonBlank(addressLine, ctx.companyPhone(), ctx.companyEmail()),
                    FontFactory.getFont(FontFactory.HELVETICA, 9, Font.NORMAL, MUTED));
            companyInfo.setAlignment(Element.ALIGN_CENTER);
            companyInfo.setSpacingAfter(24);
            document.add(companyInfo);

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, Font.NORMAL, DARK);
            Paragraph title = new Paragraph(type.getName().toUpperCase(Locale.FRENCH), titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(6);
            document.add(title);

            Font metaFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.NORMAL, MUTED);
            Paragraph meta = new Paragraph("Référence : " + reference + "  •  Délivré le " + LocalDate.now().format(DATE_FMT), metaFont);
            meta.setAlignment(Element.ALIGN_CENTER);
            meta.setSpacingAfter(28);
            document.add(meta);

            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 11.5f, Font.NORMAL, DARK);
            Font boldFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11.5f, Font.NORMAL, DARK);

            String body = buildBody(type.getCode(), request, ctx);
            Paragraph bodyParagraph = new Paragraph(body, bodyFont);
            bodyParagraph.setAlignment(Element.ALIGN_JUSTIFIED);
            bodyParagraph.setLeading(19);
            bodyParagraph.setSpacingAfter(16);
            document.add(bodyParagraph);

            if (request.getPurpose() != null && !request.getPurpose().isBlank()) {
                Paragraph purpose = new Paragraph("Objet de la demande : " + request.getPurpose(), bodyFont);
                purpose.setLeading(19);
                purpose.setSpacingAfter(12);
                document.add(purpose);
            }
            if (request.getAddressedTo() != null && !request.getAddressedTo().isBlank()) {
                Paragraph addressed = new Paragraph("Document établi à l'attention de : " + request.getAddressedTo(), boldFont);
                addressed.setSpacingAfter(24);
                document.add(addressed);
            }

            Paragraph closing = new Paragraph("La présente attestation est délivrée à l'intéressé(e) pour servir et valoir ce que de droit.", bodyFont);
            closing.setAlignment(Element.ALIGN_JUSTIFIED);
            closing.setLeading(19);
            closing.setSpacingAfter(40);
            document.add(closing);

            Paragraph signature = new Paragraph("Fait à " + ctx.companyCity() + ", le " + LocalDate.now().format(DATE_FMT)
                    + "\n\nLe service des Ressources Humaines\n" + ctx.companyName(), bodyFont);
            signature.setAlignment(Element.ALIGN_RIGHT);
            signature.setLeading(20);
            document.add(signature);

            document.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Erreur lors de la génération du PDF", ex);
        }
    }

    private String buildBody(String code, DocumentRequest request, PdfContext ctx) {
        Employee e = ctx.employee();
        String identity = "M./Mme " + e.fullName()
                + (e.getDateOfBirth() != null ? ", né(e) le " + e.getDateOfBirth().format(DATE_FMT) : "")
                + (e.getPlaceOfBirth() != null ? " à " + e.getPlaceOfBirth() : "")
                + ", immatriculé(e) sous le numéro " + e.getEmployeeNumber();
        String position = ctx.positionName() + " au sein du département " + ctx.departmentName();

        return switch (code) {
            case "WORK_CERTIFICATE" -> "Nous, soussignés, " + ctx.companyName() + ", attestons que " + identity
                    + ", fait partie de notre effectif depuis le " + e.getHireDate().format(DATE_FMT)
                    + " en qualité de " + position + ".";
            case "SALARY_CERTIFICATE" -> "Nous, soussignés, " + ctx.companyName() + ", attestons que " + identity
                    + ", fait partie de notre effectif depuis le " + e.getHireDate().format(DATE_FMT)
                    + " en qualité de " + position + ", et perçoit actuellement une rémunération mensuelle brute de base de "
                    + formatSalary(e.getBaseSalary(), ctx.currency()) + ".";
            case "ATTENDANCE_CERTIFICATE" -> "Nous, soussignés, " + ctx.companyName() + ", attestons que " + identity
                    + ", en qualité de " + position + ", a assuré sa présence dans nos locaux sur la période du "
                    + (request.getAttendanceFrom() == null ? "-" : request.getAttendanceFrom().format(DATE_FMT))
                    + " au " + (request.getAttendanceTo() == null ? "-" : request.getAttendanceTo().format(DATE_FMT))
                    + ", soit " + ctx.presentDays() + " jour(s) de présence effective enregistrée(s)"
                    + (ctx.absentDays() > 0 ? " (" + ctx.absentDays() + " jour(s) d'absence enregistrée(s) sur la période)" : "") + ".";
            case "EMPLOYMENT_CERTIFICATE" -> "Nous, soussignés, " + ctx.companyName() + ", certifions que " + identity
                    + ", a été employé(e) au sein de notre entreprise du " + e.getHireDate().format(DATE_FMT)
                    + " au " + (e.getEndDate() == null ? LocalDate.now().format(DATE_FMT) : e.getEndDate().format(DATE_FMT))
                    + ", en dernier lieu en qualité de " + position + ". " + "L'intéressé(e) est libre de tout engagement envers notre société.";
            default -> "Nous, soussignés, " + ctx.companyName() + ", attestons que " + identity + ", en qualité de " + position + ".";
        };
    }

    private String formatSalary(BigDecimal salary, String currency) {
        if (salary == null) {
            return "rémunération non communiquée";
        }
        return String.format(Locale.FRENCH, "%,.2f %s", salary, currency);
    }

    private String joinNonBlank(String... values) {
        StringBuilder sb = new StringBuilder();
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(" • ");
                }
                sb.append(v.trim());
            }
        }
        return sb.toString();
    }
}
