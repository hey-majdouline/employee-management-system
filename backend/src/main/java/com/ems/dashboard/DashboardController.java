package com.ems.dashboard;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('PERM_dashboard:self')")
    public Map<String, Object> me() {
        return dashboardService.me();
    }

    @GetMapping("/team")
    @PreAuthorize("hasAuthority('PERM_dashboard:team')")
    public Map<String, Object> team() {
        return dashboardService.team();
    }

    @GetMapping("/hr")
    @PreAuthorize("hasAuthority('PERM_dashboard:hr')")
    public Map<String, Object> hr() {
        return dashboardService.hr();
    }

    @GetMapping("/global")
    @PreAuthorize("hasAuthority('PERM_dashboard:global')")
    public Map<String, Object> global() {
        return dashboardService.global();
    }
}
