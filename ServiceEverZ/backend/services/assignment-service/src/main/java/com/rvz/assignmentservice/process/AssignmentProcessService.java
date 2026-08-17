package com.rvz.assignmentservice.process;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.kie.api.runtime.KieSession;
import org.kie.api.runtime.process.ProcessInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.rvz.assignmentservice.rules.AssignmentDecisionService;

/**
 * Thin bridge between {@code AssignmentServiceImpl} and the embedded jBPM
 * engine. Starts the "Wait for Engineer Acknowledgement" process right
 * after Drools has assigned an engineer, and signals it when the engineer
 * acknowledges via the existing REST endpoint.
 *
 * This class makes no assignment decisions itself - the boundary timer
 * duration it passes into the process comes straight from
 * {@link AssignmentDecisionService} (Drools), the same call
 * {@code AssignmentServiceImpl} already used for
 * {@code checkAndReassignIfTimeout}. It only starts/advances the workflow.
 *
 * The shared {@link KieSession} is not thread-safe, so all access to it is
 * synchronized here.
 */
@Service
public class AssignmentProcessService {

    private static final Logger log = LoggerFactory.getLogger(AssignmentProcessService.class);

    private final KieSession kieSession;
    private final AssignmentDecisionService decisionService;

    public AssignmentProcessService(KieSession processKieSession, AssignmentDecisionService decisionService) {
        this.kieSession = processKieSession;
        this.decisionService = decisionService;
    }

    /**
     * Starts a new process instance for a freshly auto-assigned ticket.
     * The boundary timer duration is the same Drools-computed value the old
     * {@code AcknowledgementTimeoutScheduler} used, expressed as an
     * ISO-8601 duration for the BPMN timer (e.g. 30 minutes -> "PT30M").
     *
     * @return the started process instance id (also mirrored onto the
     *         TicketAssignment row by the acknowledgement task handler)
     */
    public Long startAcknowledgementProcess(Long ticketId, String priority) {
        int timeoutMinutes = decisionService.reassignmentTimeoutMinutes(priority);

        Map<String, Object> params = new HashMap<>();
        params.put(ProcessConstants.VAR_TICKET_ID, ticketId);
        params.put(ProcessConstants.VAR_TIMEOUT_DURATION, "PT" + timeoutMinutes + "M");

        synchronized (kieSession) {
            ProcessInstance instance = kieSession.startProcess(ProcessConstants.PROCESS_ID, params);
            log.info("Started jBPM process instanceId={} for ticketId={} (ack timeout={}m)",
                    instance.getId(), ticketId, timeoutMinutes);
            return instance.getId();
        }
    }

    /**
     * Completes the pending acknowledgement work item so the process moves
     * from the "Wait for Engineer Acknowledgement" task to the End event.
     * Callers should skip calling this entirely when there is no active
     * work item (e.g. manual assignments, which start already-acknowledged
     * and never enter the process).
     */
    public void completeAcknowledgement(Long workItemId, Long ticketId) {
        synchronized (kieSession) {
            kieSession.getWorkItemManager().completeWorkItem(workItemId, Collections.emptyMap());
        }
        log.info("Completed jBPM acknowledgement work item {} for ticketId={}", workItemId, ticketId);
    }
}
