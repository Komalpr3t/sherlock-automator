package com.sherlock.automator.diagnosis;

import com.sherlock.automator.incident.Incident;
import com.sherlock.automator.kubernetes.WorkloadSnapshot;

import java.util.Optional;

public interface DiagnosisRule {

    int priority();

    Optional<DiagnosisResult> evaluate(WorkloadSnapshot snapshot, Incident incident, DiagnosisEvidence evidence);
}
