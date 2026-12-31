package com.ems.attendance;

import com.ems.attendance.AttendanceDtos.AbsenceRequest;
import com.ems.attendance.AttendanceDtos.AbsenceResponse;
import com.ems.attendance.AttendanceDtos.AttendanceResponse;
import com.ems.attendance.AttendanceDtos.CorrectionRequest;
import com.ems.attendance.AttendanceDtos.CorrectionResponse;
import com.ems.attendance.AttendanceDtos.JustificationRequest;
import com.ems.attendance.AttendanceDtos.JustificationReviewRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    // ------------------------- Pointage -------------------------

    @PostMapping("/attendance/check-in")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_attendance:check')")
    public AttendanceResponse checkIn() {
        return attendanceService.checkIn();
    }

    @PostMapping("/attendance/check-out")
    @PreAuthorize("hasAuthority('PERM_attendance:check')")
    public AttendanceResponse checkOut() {
        return attendanceService.checkOut();
    }

    @GetMapping("/attendance/me")
    @PreAuthorize("hasAuthority('PERM_attendance:read:self')")
    public List<AttendanceResponse> myAttendance(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listMine(from, to);
    }

    @GetMapping("/attendance/team")
    @PreAuthorize("hasAuthority('PERM_attendance:read:team')")
    public List<AttendanceResponse> teamAttendance(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listTeam(from, to);
    }

    @GetMapping("/attendance")
    @PreAuthorize("hasAuthority('PERM_attendance:read:all')")
    public List<AttendanceResponse> allAttendance(@RequestParam(required = false) Long employeeId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listAll(employeeId, from, to);
    }

    @PostMapping("/attendance/{id}/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_attendance:correct')")
    public AttendanceResponse correct(@PathVariable Long id, @Valid @RequestBody CorrectionRequest request) {
        return attendanceService.correct(id, request);
    }

    @GetMapping("/attendance/{id}/corrections")
    @PreAuthorize("hasAnyAuthority('PERM_attendance:read:all', 'PERM_attendance:correct')")
    public List<CorrectionResponse> corrections(@PathVariable Long id) {
        return attendanceService.corrections(id);
    }

    // ------------------------- Absences -------------------------

    @GetMapping("/absences/me")
    @PreAuthorize("hasAuthority('PERM_attendance:read:self')")
    public List<AbsenceResponse> myAbsences(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listMyAbsences(from, to);
    }

    @GetMapping("/absences/team")
    @PreAuthorize("hasAuthority('PERM_attendance:read:team')")
    public List<AbsenceResponse> teamAbsences(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listTeamAbsences(from, to);
    }

    @GetMapping("/absences")
    @PreAuthorize("hasAuthority('PERM_attendance:read:all')")
    public List<AbsenceResponse> allAbsences(@RequestParam(required = false) Long employeeId,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.listAllAbsences(employeeId, from, to);
    }

    @PostMapping("/absences")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_absence:manage')")
    public AbsenceResponse createAbsence(@Valid @RequestBody AbsenceRequest request) {
        return attendanceService.createAbsence(request);
    }

    @PatchMapping("/absences/{id}")
    @PreAuthorize("hasAuthority('PERM_absence:manage')")
    public AbsenceResponse updateAbsence(@PathVariable Long id, @Valid @RequestBody AbsenceRequest request) {
        return attendanceService.updateAbsence(id, request);
    }

    @PostMapping(value = "/absences/{id}/justification", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_attendance:read:self')")
    public AbsenceResponse submitJustification(@PathVariable Long id, @Valid @RequestBody JustificationRequest request) {
        return attendanceService.submitJustification(id, request);
    }

    @PostMapping(value = "/absences/{id}/justification", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_attendance:read:self')")
    public AbsenceResponse submitJustificationWithAttachment(@PathVariable Long id,
                                                             @RequestParam("reason") String reason,
                                                             @RequestPart(value = "file", required = false) MultipartFile file) {
        return attendanceService.submitJustification(id, reason, file);
    }

    @GetMapping("/absences/{id}/justification/attachment")
    @PreAuthorize("hasAnyAuthority('PERM_attendance:read:self', 'PERM_attendance:read:team', 'PERM_absence:manage')")
    public ResponseEntity<byte[]> downloadJustificationAttachment(@PathVariable Long id) {
        AttendanceService.AttachmentFile file = attendanceService.downloadJustificationAttachment(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentDisposition(ContentDisposition.attachment().filename(file.fileName(), StandardCharsets.UTF_8).build());
        headers.setContentLength(file.content().length);
        return new ResponseEntity<>(file.content(), headers, HttpStatus.OK);
    }

    @PostMapping("/absences/{id}/justification/approve")
    @PreAuthorize("hasAuthority('PERM_absence:manage')")
    public AbsenceResponse approveJustification(@PathVariable Long id,
                                                @Valid @RequestBody(required = false) JustificationReviewRequest request) {
        return attendanceService.reviewJustification(id, true, request);
    }

    @PostMapping("/absences/{id}/justification/reject")
    @PreAuthorize("hasAuthority('PERM_absence:manage')")
    public AbsenceResponse rejectJustification(@PathVariable Long id,
                                               @Valid @RequestBody(required = false) JustificationReviewRequest request) {
        return attendanceService.reviewJustification(id, false, request);
    }
}
