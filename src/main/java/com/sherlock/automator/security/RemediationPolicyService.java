package com.sherlock.automator.security;

import com.sherlock.automator.configuration.SherlockProperties;
import com.sherlock.automator.diagnosis.DiagnosisResult;
import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.remediation.RemediationActionType;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

@Service
public class RemediationPolicyService {

    private static final Set<String> ALWAYS_PROTECTED_NAMESPACES = Set.of(
            "kube-system", "kube-public", "kube-node-lease"
    );

    private final SherlockProperties properties;

    public RemediationPolicyService(SherlockProperties properties) {
        this.properties = properties;
    }

    public PolicyDecision evaluate(Incident incident, DiagnosisResult diagnosis, RemediationActionType actionType, boolean manualApprovalGranted) {
        String namespace = incident.getNamespace();
        String workload = incident.getDeploymentName() != null && !incident.getDeploymentName().isBlank()
                ? incident.getDeploymentName()
                : incident.getWorkloadName();

        if (namespace == null || namespace.isBlank()) {
            return PolicyDecision.deny("Missing target namespace");
        }
        String normalizedNs = namespace.trim().toLowerCase();
        if (ALWAYS_PROTECTED_NAMESPACES.contains(normalizedNs)) {
            return PolicyDecision.deny("Namespace '" + namespace + "' is system-protected and never eligible for automated remediation");
        }

        List<String> blockedNamespaces = properties.getSecurity().getBlockedNamespaces();
        if (blockedNamespaces != null && blockedNamespaces.stream().anyMatch(ns -> ns.equalsIgnoreCase(namespace))) {
            return PolicyDecision.deny("Namespace '" + namespace + "' is explicitly blocked by security policy");
        }

        List<String> allowedNamespaces = properties.getSecurity().getAllowedNamespaces();
        if (allowedNamespaces != null && !allowedNamespaces.isEmpty()
                && allowedNamespaces.stream().noneMatch(ns -> ns.equalsIgnoreCase(namespace))) {
            return PolicyDecision.deny("Namespace '" + namespace + "' is not in allowedNamespaces policy");
        }

        List<String> blockedWorkloads = properties.getSecurity().getBlockedWorkloads();
        if (workload != null && blockedWorkloads != null
                && blockedWorkloads.stream().anyMatch(w -> w.equalsIgnoreCase(workload))) {
            return PolicyDecision.deny("Workload '" + workload + "' is protected by blockedWorkloads policy");
        }

        List<String> allowedWorkloads = properties.getSecurity().getAllowedWorkloads();
        if (allowedWorkloads != null && !allowedWorkloads.isEmpty()
                && (workload == null || allowedWorkloads.stream().noneMatch(w -> w.equalsIgnoreCase(workload)))) {
            return PolicyDecision.deny("Workload '" + workload + "' is not in allowedWorkloads policy");
        }

        if (actionType == RemediationActionType.NONE || actionType == RemediationActionType.REPORT_ONLY) {
            return PolicyDecision.allow("Non-mutating reporting action");
        }

        if (diagnosis != null && !diagnosis.autoRemediable() && !manualApprovalGranted) {
            return PolicyDecision.deny("Diagnosis category " + diagnosis.category() + " is not eligible for automated mutation");
        }

        if (!manualApprovalGranted) {
            Set<String> approvalActions = properties.getRemediation().getRequireApprovalForActions();
            if (approvalActions != null && approvalActions.contains(actionType.name())) {
                return PolicyDecision.requireApproval("Action " + actionType + " requires manual operator approval by policy");
            }

            if (actionType == RemediationActionType.ROLLOUT_RESTART_DEPLOYMENT
                    && properties.getRemediation().isRequireApprovalForSingleReplica()
                    && incident.getExpectedReplicas() != null
                    && incident.getExpectedReplicas() <= 1) {
                return PolicyDecision.requireApproval("Single-replica deployment restart requires manual approval");
            }
        }

        return PolicyDecision.allow("Eligible under namespace, workload, and action safety policies");
    }
}
