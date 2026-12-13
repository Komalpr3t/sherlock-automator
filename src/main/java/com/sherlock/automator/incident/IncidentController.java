package com.sherlock.automator.incident;

import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.diagnosis.DiagnosisService;
import com.sherlock.automator.remediation.RemediationAttempt;
import com.sherlock.automator.remediation.RemediationService;
import com.sherlock.automator.verification.VerificationResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {

    private final IncidentService incidentService;
    private final DiagnosisService diagnosisService;
    private final RemediationService remediationService;
    private final IncidentWorkflowOrchestrator orchestrator;

    public IncidentController(
            IncidentService incidentService,
            DiagnosisService diagnosisService,
            RemediationService remediationService,
            IncidentWorkflowOrchestrator orchestrator
    ) {
        this.incidentService = incidentService;
        this.diagnosisService = diagnosisService;
        this.remediationService = remediationService;
        this.orchestrator = orchestrator;
    }

    @GetMapping
    public List<IncidentSummaryDto> listIncidents(
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) String namespace
    ) {
        return incidentService.listAll(status, namespace).stream()
                .map(IncidentSummaryDto::from)
                .toList();
    }

    @GetMapping("/{id}")
    public IncidentDetailDto getIncident(@PathVariable String id) {
        return IncidentDetailDto.from(incidentService.getById(id));
    }

    @GetMapping("/{id}/diagnosis")
    public DiagnosisResult getDiagnosis(@PathVariable String id) {
        Incident incident = incidentService.getById(id);
        return incident.getDiagnosis();
    }

    @GetMapping("/{id}/remediations")
    public List<RemediationAttempt> getRemediations(@PathVariable String id) {
        return incidentService.getById(id).getRemediationAttempts();
    }

    @PostMapping("/{id}/diagnose")
    public DiagnosisResult runDiagnosis(@PathVariable String id) {
        Incident incident = incidentService.getById(id);
        return diagnosisService.diagnose(incident);
    }

    @PostMapping("/{id}/remediate")
    public RemediationAttempt triggerRemediation(
            @PathVariable String id,
            @RequestParam(defaultValue = "operator") String operator
    ) {
        Incident incident = incidentService.getById(id);
        if (incident.getDiagnosis() == null) {
            diagnosisService.diagnose(incident);
        }
        return remediationService.remediate(incident, operator, false);
    }

    @PostMapping("/{id}/approve")
    public IncidentDetailDto approve(
            @PathVariable String id,
            @Valid @RequestBody ApprovalRequestDto request
    ) {
        Incident updated = orchestrator.approveAndExecute(id, request.operator(), request.comment());
        return IncidentDetailDto.from(updated);
    }

    @PostMapping("/{id}/reject")
    public IncidentDetailDto reject(
            @PathVariable String id,
            @Valid @RequestBody ApprovalRequestDto request
    ) {
        Incident updated = orchestrator.rejectPendingApproval(id, request.operator(), request.comment());
        return IncidentDetailDto.from(updated);
    }

    @PostMapping("/{id}/verify")
    public VerificationResult verify(@PathVariable String id) {
        return orchestrator.verifyManually(id);
    }
}
