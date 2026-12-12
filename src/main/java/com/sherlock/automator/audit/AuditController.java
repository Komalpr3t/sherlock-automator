package com.sherlock.automator.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public List<AuditEvent> listAuditEvents(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String incidentId
    ) {
        if (incidentId != null && !incidentId.isBlank()) {
            return auditService.getEventsForIncident(incidentId.trim());
        }
        return auditService.getRecentEvents(limit);
    }
}
