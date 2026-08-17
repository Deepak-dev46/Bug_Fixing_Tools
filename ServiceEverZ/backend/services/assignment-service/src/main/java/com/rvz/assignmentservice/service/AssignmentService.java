
package com.rvz.assignmentservice.service;

import java.util.List;
import java.util.Map;

import com.rvz.assignmentservice.dto.request.AcknowledgeRequest;
import com.rvz.assignmentservice.dto.request.TriggerAssignmentRequest;
import com.rvz.assignmentservice.dto.response.AssignmentResponse;

public interface AssignmentService {
    AssignmentResponse triggerAssignment(TriggerAssignmentRequest request);
    AssignmentResponse acknowledgeTicket(AcknowledgeRequest request);
    AssignmentResponse checkAndReassignIfTimeout(Long ticketId);

    // ── jBPM integration ─────────────────────────────────────────────────────
    // Called by EngineerAcknowledgementTaskHandler once the process parks at
    // the "Wait for Engineer Acknowledgement" node, so acknowledgeTicket() can
    // later find and complete the right work item.
    void linkAcknowledgementWorkItem(Long ticketId, Long processInstanceId, Long workItemId);

    // Called by ReassignEngineerWorkItemHandler when the BPMN boundary timer
    // fires. Reuses the exact same Drools-backed selection logic as
    // checkAndReassignIfTimeout, but skips the elapsed-time re-check since
    // jBPM's timer (itself set from the Drools-computed duration) already
    // enforced it - only the acknowledgement race is re-checked.
    AssignmentResponse reassignFromWorkflowTimeout(Long ticketId);

    AssignmentResponse getAssignment(Long ticketId);
    List<AssignmentResponse> getAssignmentsBySupportPerson(Long supportPersonId);

    // Called when admin assigns SUPPORT_PERSONNEL role to a user
    void addSupportPersonnelCapacity(Long userId, String fullName);

    // ── Monitor / ITSM endpoints ─────────────────────────────────────────────
    // Returns all assignment records as maps (for monitor page)
    List<Map<String, Object>> getAllAssignments();

    // Returns assignments filtered by status (ASSIGNED / OPEN / REASSIGNED)
    List<AssignmentResponse> getAssignmentsByStatus(String status);
}
