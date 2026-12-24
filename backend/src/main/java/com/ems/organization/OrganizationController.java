package com.ems.organization;

import com.ems.organization.OrganizationDtos.DepartmentRequest;
import com.ems.organization.OrganizationDtos.DepartmentResponse;
import com.ems.organization.OrganizationDtos.HolidayRequest;
import com.ems.organization.OrganizationDtos.HolidayResponse;
import com.ems.organization.OrganizationDtos.PositionRequest;
import com.ems.organization.OrganizationDtos.PositionResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class OrganizationController {

    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    // ------------------------- Départements -------------------------

    @GetMapping("/departments")
    @PreAuthorize("hasAuthority('PERM_organization:read')")
    public List<DepartmentResponse> listDepartments(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return organizationService.listDepartments(activeOnly);
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_organization:manage')")
    public DepartmentResponse createDepartment(@Valid @RequestBody DepartmentRequest request) {
        return organizationService.createDepartment(request);
    }

    @PatchMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('PERM_organization:manage')")
    public DepartmentResponse updateDepartment(@PathVariable Long id, @Valid @RequestBody DepartmentRequest request) {
        return organizationService.updateDepartment(id, request);
    }

    // ------------------------- Postes -------------------------

    @GetMapping("/positions")
    @PreAuthorize("hasAuthority('PERM_organization:read')")
    public List<PositionResponse> listPositions(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return organizationService.listPositions(activeOnly);
    }

    @PostMapping("/positions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_organization:manage')")
    public PositionResponse createPosition(@Valid @RequestBody PositionRequest request) {
        return organizationService.createPosition(request);
    }

    @PatchMapping("/positions/{id}")
    @PreAuthorize("hasAuthority('PERM_organization:manage')")
    public PositionResponse updatePosition(@PathVariable Long id, @Valid @RequestBody PositionRequest request) {
        return organizationService.updatePosition(id, request);
    }

    // ------------------------- Jours fériés -------------------------

    @GetMapping("/public-holidays")
    @PreAuthorize("hasAuthority('PERM_organization:read')")
    public List<HolidayResponse> listHolidays(@RequestParam(required = false) Integer year) {
        return organizationService.listHolidays(year);
    }

    @PostMapping("/public-holidays")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_holiday:manage')")
    public HolidayResponse createHoliday(@Valid @RequestBody HolidayRequest request) {
        return organizationService.createHoliday(request);
    }

    @DeleteMapping("/public-holidays/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PERM_holiday:manage')")
    public void deleteHoliday(@PathVariable Long id) {
        organizationService.deleteHoliday(id);
    }
}
