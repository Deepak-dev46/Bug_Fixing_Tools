package com.rvz.incidentservice.workflow;

import java.util.EnumSet;
import java.util.Set;

/**
 * Internal workflow-engine representation of the Incident Intake & Triage
 * process that used to be modelled as a jBPM BPMN diagram:
 *
 *   Reported → Categorized → Assigned → Investigating → Resolved → Closed
 *
 * This enum + {@link IncidentWorkflowEngine} is a pure-Java, rule-based
 * replacement for the jBPM process definition. It is intentionally kept
 * separate from the legacy free-text {@code Incident.status} column so that
 * NOTHING that already reads/writes that column (controller, frontend,
 * other services) is affected. {@code workflowStage} is an additive column
 * that mirrors the legacy status automatically.
 */
public enum IncidentStatus {
    REPORTED,
    CATEGORIZED,
    ASSIGNED,
    INVESTIGATING,
    RESOLVED,
    CLOSED;

    /** Legal forward transitions for each stage (the "process flow"). */
    public Set<IncidentStatus> nextAllowed() {
        switch (this) {
            case REPORTED:      return EnumSet.of(CATEGORIZED, ASSIGNED);
            case CATEGORIZED:   return EnumSet.of(ASSIGNED, INVESTIGATING);
            case ASSIGNED:      return EnumSet.of(INVESTIGATING);
            case INVESTIGATING: return EnumSet.of(RESOLVED);
            case RESOLVED:      return EnumSet.of(CLOSED, INVESTIGATING); // reopen allowed
            case CLOSED:        return EnumSet.noneOf(IncidentStatus.class);
            default:            return EnumSet.noneOf(IncidentStatus.class);
        }
    }

    public boolean canTransitionTo(IncidentStatus target) {
        return this == target || nextAllowed().contains(target);
    }
}
