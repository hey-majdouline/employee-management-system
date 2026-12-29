package com.ems.employee;

import com.ems.common.PageResponse;
import com.ems.employee.EmployeeDtos.CreateEmployeeRequest;
import com.ems.employee.EmployeeDtos.CreatedEmployeeResponse;
import com.ems.employee.EmployeeDtos.EmployeeResponse;
import com.ems.employee.EmployeeDtos.UpdateEmployeeRequest;
import com.ems.employee.EmployeeDtos.UpdateSelfRequest;
import com.ems.employee.entity.EmployeeStatus;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = employeeService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_employee:read:all')")
    public PageResponse<EmployeeResponse> list(@RequestParam(required = false) String search,
                                               @RequestParam(required = false) Long departmentId,
                                               @RequestParam(required = false) EmployeeStatus status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return employeeService.list(search, departmentId, status, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('PERM_employee:read:self')")
    public EmployeeResponse me() {
        return employeeService.me();
    }

    @PatchMapping("/me")
    @PreAuthorize("hasAuthority('PERM_employee:update:self')")
    public EmployeeResponse updateMe(@Valid @RequestBody UpdateSelfRequest request) {
        return employeeService.updateSelf(request);
    }

    @GetMapping("/team")
    @PreAuthorize("hasAuthority('PERM_employee:read:team')")
    public List<EmployeeResponse> team() {
        return employeeService.team();
    }

    @GetMapping("/managers")
    @PreAuthorize("hasAnyAuthority('PERM_employee:manage', 'PERM_employee:read:all')")
    public List<EmployeeResponse> managers() {
        return employeeService.managers();
    }

    @GetMapping("/{id}")
    public EmployeeResponse get(@PathVariable Long id) {
        return employeeService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_employee:manage')")
    public CreatedEmployeeResponse create(@Valid @RequestBody CreateEmployeeRequest request) {
        return employeeService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_employee:manage')")
    public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEmployeeRequest request) {
        return employeeService.update(id, request);
    }

    @PatchMapping("/{id}/archive")
    @PreAuthorize("hasAuthority('PERM_employee:manage')")
    public EmployeeResponse archive(@PathVariable Long id) {
        return employeeService.archive(id);
    }

    @PatchMapping("/{id}/reactivate")
    @PreAuthorize("hasAuthority('PERM_employee:manage')")
    public EmployeeResponse reactivate(@PathVariable Long id) {
        return employeeService.reactivate(id);
    }
}
