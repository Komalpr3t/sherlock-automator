let selectedIncidentId = null;

async function fetchJson(url, options = {}) {
    const res = await fetch(url, options);
    if (!res.ok) {
        const text = await res.text();
        throw new Error(`${res.status}: ${text}`);
    }
    return res.json();
}

function statusPill(status) {
    const map = {
        RESOLVED: 'pill-ok',
        VERIFIED_HEALTHY: 'pill-ok',
        EXECUTED: 'pill-ok',
        OPEN: 'pill-info',
        DIAGNOSING: 'pill-info',
        DIAGNOSED: 'pill-info',
        VERIFYING: 'pill-info',
        REMEDIATING: 'pill-warn',
        AWAITING_APPROVAL: 'pill-warn',
        ESCALATED: 'pill-warn',
        COOLDOWN_ACTIVE: 'pill-warn',
        FAILED: 'pill-danger',
        BLOCKED_BY_POLICY: 'pill-danger',
        FAILED_TIMEOUT: 'pill-danger'
    };
    const cls = map[status] || 'pill-neutral';
    return `<span class="pill ${cls}">${escapeHtml(status || 'UNKNOWN')}</span>`;
}

function escapeHtml(str) {
    return String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function formatTime(iso) {
    if (!iso) return '-';
    return new Date(iso).toLocaleTimeString();
}

async function loadDashboard() {
    try {
        const [overview, audit] = await Promise.all([
            fetchJson('/api/v1/monitoring/overview'),
            fetchJson('/api/v1/audit?limit=30')
        ]);

        document.getElementById('kpi-total').textContent = overview.totalIncidents;
        document.getElementById('kpi-active').textContent = overview.activeIncidents;
        document.getElementById('kpi-resolved').textContent = overview.resolvedIncidents;
        document.getElementById('kpi-approval').textContent = overview.awaitingApprovalIncidents;
        document.getElementById('kpi-escalated').textContent = overview.escalatedIncidents;
        document.getElementById('kpi-failed-rem').textContent = overview.failedRemediationAttempts;

        const k8sPill = document.getElementById('k8s-status-pill');
        if (overview.kubernetesHealth?.connected) {
            k8sPill.className = 'pill pill-ok';
            k8sPill.textContent = `K8s: Connected (${overview.kubernetesHealth.clusterContext})`;
        } else {
            k8sPill.className = 'pill pill-warn';
            k8sPill.textContent = 'K8s: Disconnected';
        }

        const promPill = document.getElementById('prom-status-pill');
        if (overview.prometheusStatus?.reachable) {
            promPill.className = 'pill pill-ok';
            promPill.textContent = 'Prometheus: Connected';
        } else if (overview.prometheusStatus?.prometheusEnabled) {
            promPill.className = 'pill pill-danger';
            promPill.textContent = 'Prometheus: Unreachable';
        } else {
            promPill.className = 'pill pill-neutral';
            promPill.textContent = 'Prometheus: Disabled';
        }

        renderIncidents(overview.recentIncidents || []);
        renderWorkloads(overview.workloads || []);
        renderRemediations(overview.recentRemediations || []);
        renderAudit(audit || []);

        if (selectedIncidentId) {
            inspectIncident(selectedIncidentId);
        }
    } catch (err) {
        console.error('Failed to refresh dashboard:', err);
    }
}

function renderIncidents(incidents) {
    const filter = document.getElementById('status-filter').value;
    const filtered = filter ? incidents.filter(i => i.status === filter) : incidents;
    const tbody = document.getElementById('incidents-tbody');
    if (!filtered.length) {
        tbody.innerHTML = '<tr><td colspan="7" class="muted">No matching incidents.</td></tr>';
        return;
    }

    tbody.innerHTML = filtered.map(inc => {
        const approveBtns = inc.status === 'AWAITING_APPROVAL'
            ? `<button class="btn btn-ok" onclick="approveIncident('${inc.id}')">Approve</button>
               <button class="btn btn-danger" onclick="rejectIncident('${inc.id}')">Reject</button>`
            : '';
        return `
            <tr>
                <td><strong>${escapeHtml(inc.id)}</strong><br><span class="muted">${formatTime(inc.createdAt)}</span></td>
                <td>${escapeHtml(inc.alertName)}<br><span class="muted">${escapeHtml(inc.severity)}</span></td>
                <td>${escapeHtml(inc.namespace)}/${escapeHtml(inc.workloadName || inc.podName)}</td>
                <td>${escapeHtml(inc.diagnosisCategory || 'PENDING')}</td>
                <td>${statusPill(inc.status)}</td>
                <td>${inc.occurrenceCount}</td>
                <td>
                    <div class="action-group">
                        <button class="btn btn-secondary" onclick="inspectIncident('${inc.id}')">Inspect</button>
                        <button class="btn btn-secondary" onclick="verifyIncident('${inc.id}')">Verify</button>
                        ${approveBtns}
                    </div>
                </td>
            </tr>
        `;
    }).join('');
}

function renderWorkloads(workloads) {
    const tbody = document.getElementById('workloads-tbody');
    if (!workloads.length) {
        tbody.innerHTML = '<tr><td colspan="5" class="muted">No deployments discovered or cluster disconnected.</td></tr>';
        return;
    }
    tbody.innerHTML = workloads.map(w => {
        const healthy = w.desiredReplicas > 0 && w.availableReplicas >= w.desiredReplicas && w.readyReplicas >= w.desiredReplicas;
        return `
            <tr>
                <td>${escapeHtml(w.namespace)}</td>
                <td><strong>${escapeHtml(w.name)}</strong></td>
                <td>${w.readyReplicas} / ${w.desiredReplicas}</td>
                <td>${w.availableReplicas}</td>
                <td>${healthy ? '<span class="pill pill-ok">HEALTHY</span>' : '<span class="pill pill-danger">DEGRADED</span>'}</td>
            </tr>
        `;
    }).join('');
}

function renderRemediations(items) {
    const tbody = document.getElementById('remediations-tbody');
    if (!items.length) {
        tbody.innerHTML = '<tr><td colspan="6" class="muted">No remediation attempts yet.</td></tr>';
        return;
    }
    tbody.innerHTML = items.map(r => `
        <tr>
            <td>${formatTime(r.executedAt)}</td>
            <td>${escapeHtml(r.incidentId)}</td>
            <td>${escapeHtml(r.actionType)}</td>
            <td>${escapeHtml(r.targetNamespace)}/${escapeHtml(r.targetName)}</td>
            <td>${statusPill(r.status)}</td>
            <td>${escapeHtml(r.details || r.reason)}</td>
        </tr>
    `).join('');
}

function renderAudit(events) {
    const tbody = document.getElementById('audit-tbody');
    if (!events.length) {
        tbody.innerHTML = '<tr><td colspan="5" class="muted">No audit events recorded yet.</td></tr>';
        return;
    }
    tbody.innerHTML = events.map(e => `
        <tr>
            <td>${formatTime(e.timestamp)}</td>
            <td>${escapeHtml(e.eventType)}</td>
            <td>${escapeHtml(e.actor)}</td>
            <td>${escapeHtml((e.namespace || '-') + '/' + (e.workload || '-'))}</td>
            <td>${escapeHtml(e.outcome)}</td>
        </tr>
    `).join('');
}

async function inspectIncident(id) {
    selectedIncidentId = id;
    document.getElementById('inspector-id').textContent = id;
    try {
        const detail = await fetchJson(`/api/v1/incidents/${encodeURIComponent(id)}`);
        document.getElementById('inspector-body').innerHTML = `
            <p><strong>Status:</strong> ${statusPill(detail.status)} &nbsp; <strong>Outcome:</strong> ${escapeHtml(detail.outcomeMessage || '-')}</p>
            <p style="margin-top:6px;"><strong>Diagnosis:</strong> ${escapeHtml(detail.diagnosis?.rootCause || 'Not yet diagnosed')}</p>
            <p style="margin-top:6px;"><strong>Recommended Action:</strong> ${escapeHtml(detail.diagnosis?.recommendedAction || '-')}</p>
            <pre style="margin-top:10px;">${escapeHtml(JSON.stringify(detail, null, 2))}</pre>
        `;
    } catch (err) {
        document.getElementById('inspector-body').textContent = 'Failed to load incident details: ' + err.message;
    }
}

async function approveIncident(id) {
    await fetchJson(`/api/v1/incidents/${encodeURIComponent(id)}/approve`, {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({operator: 'dashboard-sre', comment: 'Approved via dashboard'})
    });
    loadDashboard();
}

async function rejectIncident(id) {
    await fetchJson(`/api/v1/incidents/${encodeURIComponent(id)}/reject`, {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({operator: 'dashboard-sre', comment: 'Rejected via dashboard'})
    });
    loadDashboard();
}

async function verifyIncident(id) {
    await fetchJson(`/api/v1/incidents/${encodeURIComponent(id)}/verify`, {method: 'POST'});
    loadDashboard();
}

document.getElementById('refresh-btn').addEventListener('click', loadDashboard);
document.getElementById('status-filter').addEventListener('change', loadDashboard);

document.getElementById('sim-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const feedback = document.getElementById('sim-feedback');
    feedback.textContent = 'Sending...';
    const payload = {
        receiver: 'sherlock-webhook',
        status: 'firing',
        alerts: [{
            status: 'firing',
            labels: {
                alertname: document.getElementById('sim-alertname').value.trim(),
                namespace: document.getElementById('sim-namespace').value.trim(),
                pod: document.getElementById('sim-pod').value.trim(),
                deployment: document.getElementById('sim-deployment').value.trim(),
                severity: document.getElementById('sim-severity').value
            },
            annotations: {
                summary: document.getElementById('sim-summary').value.trim()
            }
        }]
    };
    try {
        const res = await fetchJson('/api/v1/alerts/webhook?sync=true', {
            method: 'POST',
            headers: {'Content-Type': 'application/json'},
            body: JSON.stringify(payload)
        });
        feedback.textContent = res.message;
        if (res.incidentIds && res.incidentIds.length) {
            selectedIncidentId = res.incidentIds[0];
        }
        await loadDashboard();
    } catch (err) {
        feedback.textContent = 'Error: ' + err.message;
    }
});

loadDashboard();
setInterval(loadDashboard, 10000);
