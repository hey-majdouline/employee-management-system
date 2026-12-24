package com.ems.leave;

import com.ems.common.PageResponse;
import com.ems.leave.LeaveDtos.BalanceResponse;
import com.ems.leave.LeaveDtos.CancelLeaveRequest;
import com.ems.leave.LeaveDtos.CreateLeaveRequest;
import com.ems.leave.LeaveDtos.DecisionRequest;
import com.ems.leave.LeaveDtos.LeaveHistoryResponse;
import com.ems.leave.LeaveDtos.LeaveRequestResponse;
import com.ems.leave.LeaveDtos.LeaveTypeRequest;
import com.ems.leave.LeaveDtos.LeaveTypeResponse;
import com.ems.leave.LeaveDtos.UpdateBalanceRequest;
import com.ems.leave.entity.LeaveStatus;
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
@RequestMapping("/api/v1")
public class LeaveController {

    private final LeaveService leaveService;

    public LeaveController(LeaveService leaveService) {
        this.leaveService = leaveService;
    }

    // ------------------------- Types de congés -------------------------

    @GetMapping("/leave-types")
    public List<LeaveTypeResponse> listLeaveTypes(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return leaveService.listLeaveTypes(activeOnly);
    }

    @PostMapping("/leave-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_leave:manage')")
    public LeaveTypeResponse createLeaveType(@Valid @RequestBody LeaveTypeRequest request) {
        return leaveService.createLeaveType(request);
    }

    @PatchMapping("/leave-types/{id}")
    @PreAuthorize("hasAuthority('PERM_leave:manage')")
    public LeaveTypeResponse updateLeaveType(@PathVariable Long id, @Valid @RequestBody LeaveTypeRequest request) {
        return leaveService.updateLeaveType(id, request);
    }

    // ------------------------- Soldes -------------------------

    @GetMapping("/leave-balances/me")
    @PreAuthorize("hasAuthority('PERM_leave:read:self')")
    public List<BalanceResponse> myBalances(@RequestParam(required = false) Integer year) {
        return leaveService.myBalances(year);
    }

    @GetMapping("/leave-balances/team")
    @PreAuthorize("hasAuthority('PERM_leave:read:team')")
    public List<BalanceResponse> teamBalances(@RequestParam(required = false) Integer year) {
        return leaveService.teamBalances(year);
    }

    @GetMapping("/leave-balances")
    @PreAuthorize("hasAuthority('PERM_leave:read:all')")
    public List<BalanceResponse> allBalances(@RequestParam(required = false) Integer year,
                                             @RequestParam(required = false) Long departmentId) {
        return leaveService.allBalances(year, departmentId);
    }

    @PutMapping("/leave-balances/{id}")
    @PreAuthorize("hasAuthority('PERM_leave:manage')")
    public BalanceResponse updateBalance(@PathVariable Long id, @Valid @RequestBody UpdateBalanceRequest request) {
        return leaveService.updateBalance(id, request);
    }

    // ------------------------- Demandes -------------------------

    @PostMapping("/leave-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_leave:submit')")
    public LeaveRequestResponse submit(@Valid @RequestBody CreateLeaveRequest request) {
        return leaveService.submit(request);
    }

    @GetMapping("/leave-requests/me")
    @PreAuthorize("hasAuthority('PERM_leave:read:self')")
    public PageResponse<LeaveRequestResponse> myRequests(@RequestParam(required = false) LeaveStatus status,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "20") int size) {
        return leaveService.listMine(status, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/leave-requests/team")
    @PreAuthorize("hasAuthority('PERM_leave:read:team')")
    public PageResponse<LeaveRequestResponse> teamRequests(@RequestParam(required = false) LeaveStatus status,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return leaveService.listTeam(status, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/leave-requests")
    @PreAuthorize("hasAnyAuthority('PERM_leave:read:all', 'PERM_leave:review:hr')")
    public PageResponse<LeaveRequestResponse> allRequests(@RequestParam(required = false) LeaveStatus status,
                                                          @RequestParam(required = false) Long employeeId,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return leaveService.listAll(status, employeeId, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    @GetMapping("/leave-requests/{id}")
    public LeaveRequestResponse get(@PathVariable Long id) {
        return leaveService.get(id);
    }

    @GetMapping("/leave-requests/{id}/history")
    public List<LeaveHistoryResponse> history(@PathVariable Long id) {
        return leaveService.history(id);
    }

    @PostMapping("/leave-requests/{id}/manager-decision")
    @PreAuthorize("hasAuthority('PERM_leave:review:manager')")
    public LeaveRequestResponse managerDecision(@PathVariable Long id, @Valid @RequestBody DecisionRequest request) {
        return leaveService.managerDecision(id, request);
    }

    @PostMapping("/leave-requests/{id}/hr-decision")
    @PreAuthorize("hasAuthority('PERM_leave:review:hr')")
    public LeaveRequestResponse hrDecision(@PathVariable Long id, @Valid @RequestBody DecisionRequest request) {
        return leaveService.hrDecision(id, request);
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_leave:read:self')")
    public LeaveRequestResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelLeaveRequest request) {
        return leaveService.cancel(id, request);
    }
}
