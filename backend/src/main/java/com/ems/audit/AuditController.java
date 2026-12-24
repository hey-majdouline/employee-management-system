package com.ems.audit;

import com.ems.audit.AuditDtos.AuditLogResponse;
import com.ems.common.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_audit:read')")
    public PageResponse<AuditLogResponse> list(@RequestParam(required = false) String entityType,
                                               @RequestParam(required = false) Long actorUserId,
                                               @RequestParam(required = false) String action,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return auditService.search(entityType, actorUserId, action, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }
}
