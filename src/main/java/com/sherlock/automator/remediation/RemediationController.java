package com.sherlock.automator.remediation;

import com.sherlock.automator.incident.IncidentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

@RestController
@RequestMapping("/api/v1/remediations")
public class RemediationController {

    private final IncidentService incidentService;

    public RemediationController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @GetMapping
    public List<RemediationAttempt> listAllRemediations() {
        return incidentService.listAll(null, null).stream()
                .flatMap(i -> i.getRemediationAttempts().stream())
                .sorted(Comparator.comparing(RemediationAttempt::executedAt).reversed())
                .toList();
    }
}
