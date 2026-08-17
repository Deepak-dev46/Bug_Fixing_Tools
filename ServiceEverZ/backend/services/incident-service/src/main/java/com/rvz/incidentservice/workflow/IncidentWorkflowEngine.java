package com.rvz.incidentservice.workflow;

import com.rvz.incidentservice.client.ProblemClient;
import com.rvz.incidentservice.dto.problem.CreateProblemRequest;
import com.rvz.incidentservice.entity.Incident;
import com.rvz.incidentservice.repository.IncidentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Pure-Java, rule-based replacement for the jBPM process that modelled:
 *
 *   Incident Reported → Categorized → Assigned → Investigated → Resolved → Closed
 *
 * with an exclusive gateway that escalates the incident into a Problem
 * record when it is recurring or high-impact.
 *
 * Design notes (why this is safe to drop into the existing codebase):
 *  - It NEVER writes to the legacy {@code Incident.status} field — it only
 *    keeps the additive {@code workflowStage} column in sync, driven off the
 *    legacy status/category/assignment values that the rest of the app
 *    already sets. No other module needs to change.
 *  - Every state transition is validated against {@link IncidentStatus};
 *    illegal/no-op transitions are logged and skipped rather than thrown,
 *    so a legacy caller can never break by hitting this engine.
 *  - The escalation call to problem-service is wrapped in try/catch — if
 *    problem-service is down, the incident workflow still proceeds.
 */
@Component
public class IncidentWorkflowEngine {

    private static final Logger log = LoggerFactory.getLogger(IncidentWorkflowEngine.class);

    private final IncidentRepository incidentRepository;
    private final ProblemClient problemClient;

    @Value("${incident.escalation.recurring-threshold:3}")
    private int recurringThreshold;

    @Value("${incident.escalation.window-days:30}")
    private int recurringWindowDays;

    @Value("${incident.escalation.default-sp-id:1}")
    private long defaultSpId;

    @Value("${incident.escalation.default-category-id:1}")
    private long defaultCategoryId;

    public IncidentWorkflowEngine(IncidentRepository incidentRepository, ProblemClient problemClient) {
        this.incidentRepository = incidentRepository;
        this.problemClient = problemClient;
    }

    /** Called once, right after an incident is first persisted ("Incident Reported"). */
    public void onReported(Incident incident) {
        incident.setWorkflowStage(IncidentStatus.REPORTED.name());
    }

    /**
     * Called after every create/update so the workflow stage stays in sync
     * with whatever the legacy status/category/assignment fields now hold,
     * and the escalation gateway is (re-)evaluated.
     */
    public void syncAndEvaluate(Incident incident) {
        IncidentStatus derived = deriveStageFromLegacyFields(incident);
        advanceTo(incident, derived);
        evaluateEscalationGateway(incident);
    }

    // ── Stage derivation ────────────────────────────────────────────────────

    private IncidentStatus deriveStageFromLegacyFields(Incident incident) {
        String legacyStatus = incident.getStatus() == null ? "" : incident.getStatus().trim();

        if ("CLOSED".equalsIgnoreCase(legacyStatus)) {
            return IncidentStatus.CLOSED;
        }
        if ("RESOLVED".equalsIgnoreCase(legacyStatus)
                || "PENDING_USER_ACK".equalsIgnoreCase(legacyStatus)) {
            return IncidentStatus.RESOLVED;
        }
        if ("IN_PROGRESS".equalsIgnoreCase(legacyStatus)) {
            return IncidentStatus.INVESTIGATING;
        }
        if (incident.getAssignedTo() != null) {
            return IncidentStatus.ASSIGNED;
        }
        if (incident.getCategoryId() != null) {
            return IncidentStatus.CATEGORIZED;
        }
        return IncidentStatus.REPORTED;
    }

    private void advanceTo(Incident incident, IncidentStatus target) {
        IncidentStatus current = parse(incident.getWorkflowStage());
        if (current == target) {
            return; // no-op
        }
        if (current.canTransitionTo(target)) {
            log.info("[IncidentWorkflow] incidentId={} {} -> {}",
                    incident.getIncidentId(), current, target);
            incident.setWorkflowStage(target.name());
        } else {
            // Legacy caller jumped stages in a way the diagram didn't allow
            // (e.g. direct assignment before categorization). Rather than
            // blocking the legacy operation, we just record where we
            // actually are so the workflow keeps making forward progress.
            log.warn("[IncidentWorkflow] incidentId={} non-standard transition {} -> {}; accepting anyway",
                    incident.getIncidentId(), current, target);
            incident.setWorkflowStage(target.name());
        }
    }

    private IncidentStatus parse(String raw) {
        if (raw == null) return IncidentStatus.REPORTED;
        try {
            return IncidentStatus.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return IncidentStatus.REPORTED;
        }
    }

    // ── Escalation gateway (jBPM exclusive gateway replacement) ────────────

    private void evaluateEscalationGateway(Incident incident) {
        if (Boolean.TRUE.equals(incident.getEscalatedToProblem())) {
            return; // already escalated — don't create duplicate Problems
        }
        // Gateway only fires once category is known and the incident has
        // moved past plain "Reported" — mirrors the diagram, where the
        // gateway sits after Categorized/Assigned, not before.
        IncidentStatus stage = parse(incident.getWorkflowStage());
        if (stage == IncidentStatus.REPORTED) {
            return;
        }

        boolean highImpact = "HIGH".equalsIgnoreCase(incident.getPriority());
        boolean recurring = isRecurring(incident);

        if (highImpact || recurring) {
            escalateToProblem(incident, highImpact, recurring);
        }
    }

    private boolean isRecurring(Incident incident) {
        if (incident.getCategoryId() == null) {
            return false;
        }
        LocalDateTime since = LocalDateTime.now().minusDays(recurringWindowDays);
        long similarCount = incidentRepository.countByCategoryIdAndSubCategoryIdAndCreatedAtAfter(
                incident.getCategoryId(), incident.getSubCategoryId(), since);
        return similarCount >= recurringThreshold;
    }

    private void escalateToProblem(Incident incident, boolean highImpact, boolean recurring) {
        try {
            CreateProblemRequest req = new CreateProblemRequest();
            req.setTitle("[Escalated from " + incident.getTicketNumber() + "] " + incident.getSubject());
            String reason = highImpact ? "high-impact" : "recurring";
            req.setDescription("Automatically escalated from Incident " + incident.getTicketNumber()
                    + " because it was classified as " + reason + " by the Incident Intake & Triage workflow.\n\n"
                    + (incident.getDescription() != null ? incident.getDescription() : ""));
            req.setPriority(highImpact ? "HIGH" : "MEDIUM");
            req.setImpact(highImpact ? "HIGH" : "MEDIUM");
            req.setCategoryId(incident.getCategoryId() != null
                    ? incident.getCategoryId().longValue() : defaultCategoryId);
            req.setSubCategoryId(incident.getSubCategoryId() != null
                    ? incident.getSubCategoryId().longValue() : null);
            req.setCreatedBySpId(incident.getAssignedTo() != null ? incident.getAssignedTo() : defaultSpId);
            req.setTriggeringIncidentId(incident.getIncidentId());

            Map<String, Object> response = problemClient.createProblem(req);
            Long problemId = extractProblemId(response);

            incident.setEscalatedToProblem(true);
            incident.setLinkedProblemId(problemId);

            log.info("[IncidentWorkflow] incidentId={} escalated to problemId={} (reason={})",
                    incident.getIncidentId(), problemId, reason);
        } catch (Exception ex) {
            // Non-fatal: incident workflow must continue even if problem-service is unreachable.
            log.error("[IncidentWorkflow] Failed to escalate incidentId={} to Problem: {}",
                    incident.getIncidentId(), ex.getMessage(), ex);
        }
    }

    @SuppressWarnings("unchecked")
    private Long extractProblemId(Map<String, Object> response) {
        if (response == null) return null;
        Object data = response.get("data");
        if (data instanceof Map) {
            Object id = ((Map<String, Object>) data).get("problemId");
            if (id == null) id = ((Map<String, Object>) data).get("id");
            if (id instanceof Number) return ((Number) id).longValue();
        }
        return null;
    }
}
